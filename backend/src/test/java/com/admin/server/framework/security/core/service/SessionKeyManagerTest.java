package com.admin.server.framework.security.core.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.ZSetOperations;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 会话密钥归属登记与存取测试。
 *
 * <p>用一个内存 Map 模拟 Redis 的读写与「不存在才写入」语义，
 * 让归属登记与密钥存取的交互可以按真实顺序验证，而不是逐个方法打桩。</p>
 */
@DisplayName("会话密钥归属登记与存取")
class SessionKeyManagerTest {

    private static final String CLIENT_ID = "client-0123456789";
    private static final String SIGN_KEY = SessionKeyManager.SESSION_SIGN_KEY_PREFIX + CLIENT_ID;
    private static final String SM4_KEY = SessionKeyManager.SESSION_SM4_KEY_PREFIX + CLIENT_ID;
    private static final String OWNER_KEY = SessionKeyManager.SESSION_OWNER_KEY_PREFIX + CLIENT_ID;

    /** 模拟 Redis 的内存存储 */
    private final Map<String, String> store = new HashMap<>();
    /** 模拟 Redis ZSET 索引 */
    private final Map<String, Map<String, Double>> zsetStore = new HashMap<>();
    /** 记录续期调用：键 → 续期分钟数 */
    private final Map<String, Long> expireCalls = new HashMap<>();

    private SessionKeyManager manager;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        ZSetOperations<String, String> zops = mock(ZSetOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        org.mockito.Mockito.lenient().when(redis.opsForZSet()).thenReturn(zops);

        org.mockito.Mockito.lenient().when(zops.add(anyString(), anyString(), org.mockito.ArgumentMatchers.anyDouble()))
                .thenAnswer(inv -> {
                    zsetStore.computeIfAbsent(inv.getArgument(0), k -> new HashMap<>())
                            .put(inv.getArgument(1), inv.getArgument(2));
                    return true;
                });
        org.mockito.Mockito.lenient().when(zops.zCard(anyString())).thenAnswer(inv -> {
            Map<String, Double> m = zsetStore.get(inv.<String>getArgument(0));
            return m == null ? 0L : (long) m.size();
        });
        org.mockito.Mockito.lenient().when(zops.range(anyString(), anyLong(), anyLong())).thenAnswer(inv -> {
            Map<String, Double> m = zsetStore.get(inv.<String>getArgument(0));
            if (m == null || m.isEmpty()) {
                return Set.of();
            }
            var sorted = m.entrySet().stream()
                    .sorted(Map.Entry.comparingByValue(Comparator.naturalOrder()))
                    .map(Map.Entry::getKey)
                    .toList();
            long start = inv.getArgument(1);
            long end = inv.getArgument(2);
            int toIdx = end < 0 ? sorted.size() : (int) Math.min(sorted.size(), end + 1);
            int fromIdx = (int) Math.max(0, Math.min(start, sorted.size()));
            return new LinkedHashSet<>(sorted.subList(fromIdx, toIdx));
        });
        org.mockito.Mockito.lenient().when(zops.removeRange(anyString(), anyLong(), anyLong())).thenAnswer(inv -> {
            Map<String, Double> m = zsetStore.get(inv.<String>getArgument(0));
            if (m == null || m.isEmpty()) {
                return 0L;
            }
            var sorted = m.entrySet().stream()
                    .sorted(Map.Entry.comparingByValue(Comparator.naturalOrder()))
                    .map(Map.Entry::getKey)
                    .toList();
            long start = inv.getArgument(1);
            long end = inv.getArgument(2);
            int toIdx = end < 0 ? sorted.size() : (int) Math.min(sorted.size(), end + 1);
            int fromIdx = (int) Math.max(0, Math.min(start, sorted.size()));
            var toRemove = sorted.subList(fromIdx, toIdx);
            toRemove.forEach(m::remove);
            return (long) toRemove.size();
        });
        org.mockito.Mockito.lenient().when(zops.remove(anyString(), org.mockito.ArgumentMatchers.any())).thenAnswer(inv -> {
            Map<String, Double> m = zsetStore.get(inv.<String>getArgument(0));
            return m != null && m.remove(String.valueOf(inv.<Object>getArgument(1))) != null ? 1L : 0L;
        });

        when(ops.get(anyString())).thenAnswer(inv -> store.get(inv.<String>getArgument(0)));
        when(ops.setIfAbsent(anyString(), anyString(), anyLong(), any(TimeUnit.class))).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            if (store.containsKey(key)) {
                return false;
            }
            store.put(key, inv.getArgument(1));
            return true;
        });
        doAnswer(inv -> {
            store.put(inv.getArgument(0), inv.getArgument(1));
            return null;
        }).when(ops).set(anyString(), anyString(), anyLong(), any(TimeUnit.class));
        when(redis.delete(anyCollection())).thenAnswer(inv -> {
            Collection<String> keys = inv.getArgument(0);
            keys.forEach(k -> {
                store.remove(k);
                zsetStore.remove(k);
            });
            return (long) keys.size();
        });
        when(redis.hasKey(anyString())).thenAnswer(inv -> store.containsKey(inv.<String>getArgument(0)));
        when(redis.expire(anyString(), anyLong(), any(TimeUnit.class))).thenAnswer(inv -> {
            expireCalls.put(inv.getArgument(0), inv.getArgument(1));
            return true;
        });

        manager = new SessionKeyManager(redis);
    }

    @Test
    @DisplayName("密钥不存在时创建：返回值与存储值一致，且长度、字符集正确")
    void obtainOrCreateWritesWhenAbsent() {
        String signKey = manager.obtainOrCreate(SIGN_KEY, 64, 60);
        assertEquals(64, signKey.length());
        assertTrue(signKey.matches("[0-9a-f]{64}"));
        assertEquals(signKey, store.get(SIGN_KEY));

        String sm4Key = manager.obtainOrCreate(SM4_KEY, 32, 60);
        assertEquals(32, sm4Key.length());
        assertEquals(sm4Key, store.get(SM4_KEY));
        assertNotEquals(signKey, sm4Key, "签名密钥与加密密钥各自独立生成，不得相同或互相派生");
    }

    @Test
    @DisplayName("密钥已存在时不覆盖，并续期 TTL")
    void obtainOrCreateDoesNotOverwriteExisting() {
        store.put(SIGN_KEY, "already-in-effect");
        assertEquals("already-in-effect", manager.obtainOrCreate(SIGN_KEY, 64, 60));
        assertEquals("already-in-effect", store.get(SIGN_KEY), "并发协商不得覆盖已生效的密钥");
        assertEquals(60L, expireCalls.get(SIGN_KEY),
                "客户端会定期静默协商来保活，命中已有密钥时必须续期，否则密钥会在创建后固定时刻失效");
    }

    @Test
    @DisplayName("首次登记归属不作废旧密钥，同一账号重复登记也不作废")
    void bindOwnerKeepsKeysForSameAccount() {
        store.put(SIGN_KEY, "sign-key-of-user-1");

        assertFalse(manager.bindOwner(CLIENT_ID, 1L, 60), "首次登记不属于归属变化");
        assertEquals("1", store.get(OWNER_KEY));

        assertFalse(manager.bindOwner(CLIENT_ID, 1L, 60), "同一账号重复登录不应作废自己的密钥");
        assertEquals("sign-key-of-user-1", store.get(SIGN_KEY));
    }

    @Test
    @DisplayName("归属账号变化时作废前一个账号留下的密钥")
    void bindOwnerDropsKeysWhenAccountChanges() {
        store.put(SIGN_KEY, "sign-key-of-user-1");
        store.put(SM4_KEY, "sm4-key-of-user-1");
        manager.bindOwner(CLIENT_ID, 1L, 60);

        assertTrue(manager.bindOwner(CLIENT_ID, 2L, 60), "换账号登录必须报告归属变化");
        assertEquals("2", store.get(OWNER_KEY));
        assertFalse(store.containsKey(SIGN_KEY), "前一个账号的签名密钥必须作废");
        assertFalse(store.containsKey(SM4_KEY), "前一个账号的加密密钥必须作废");
    }

    @Test
    @DisplayName("换账号后重新创建的密钥与前一个账号的密钥不同")
    void newAccountGetsFreshKey() {
        manager.bindOwner(CLIENT_ID, 1L, 60);
        String keyOfUser1 = manager.obtainOrCreate(SIGN_KEY, 64, 60);

        manager.bindOwner(CLIENT_ID, 2L, 60);
        String keyOfUser2 = manager.obtainOrCreate(SIGN_KEY, 64, 60);

        assertNotEquals(keyOfUser1, keyOfUser2, "新账号不得沿用前一个账号的密钥");
        assertEquals(keyOfUser2, store.get(SIGN_KEY));
    }

    @Test
    @DisplayName("登录态协商：归属账号可以通过，其他账号一律拒绝")
    void claimRejectsOtherAccount() {
        assertTrue(manager.claimForLoggedInUser(CLIENT_ID, 1L, 60), "尚未登记时应领取成功");
        assertEquals("1", store.get(OWNER_KEY));
        assertTrue(manager.claimForLoggedInUser(CLIENT_ID, 1L, 60), "归属账号本人应通过");

        assertFalse(manager.claimForLoggedInUser(CLIENT_ID, 2L, 60), "其他账号不得读取或重置他人的会话密钥");
        assertEquals("1", store.get(OWNER_KEY), "被拒绝的账号不得改写归属");
    }

    @Test
    @DisplayName("已登记归属的 clientId 能被识别，未登记的不能")
    void hasOwnerReflectsBinding() {
        assertFalse(manager.hasOwner(CLIENT_ID));
        manager.bindOwner(CLIENT_ID, 1L, 60);
        assertTrue(manager.hasOwner(CLIENT_ID));
    }

    @Test
    @DisplayName("isOwnedBy：未登记或归属一致时允许，归属其他账号时拒绝")
    void isOwnedByReflectsOwner() {
        assertTrue(manager.isOwnedBy(CLIENT_ID, 1L), "升级前的存量会话没有归属记录，应允许继续使用");
        manager.bindOwner(CLIENT_ID, 1L, 60);
        assertTrue(manager.isOwnedBy(CLIENT_ID, 1L));
        assertFalse(manager.isOwnedBy(CLIENT_ID, 2L));
    }

    @Test
    @DisplayName("登出只清理属于当前账号的归属与会话密钥")
    void releaseOnLogoutOnlyForOwner() {
        manager.bindOwner(CLIENT_ID, 1L, 60);
        manager.obtainOrCreate(SIGN_KEY, 64, 60);
        manager.obtainOrCreate(SM4_KEY, 32, 60);

        // 非归属账号的登出请求不得删除他人会话
        manager.releaseOnLogout(CLIENT_ID, 2L);
        assertTrue(store.containsKey(OWNER_KEY));
        assertTrue(store.containsKey(SIGN_KEY));
        assertTrue(store.containsKey(SM4_KEY));

        manager.releaseOnLogout(CLIENT_ID, 1L);
        assertFalse(store.containsKey(OWNER_KEY), "登出应释放归属");
        assertFalse(store.containsKey(SIGN_KEY), "登出应作废签名密钥");
        assertFalse(store.containsKey(SM4_KEY), "登出应作废加密密钥");
    }

    @Test
    @DisplayName("单账号绑定超过上限自动淘汰最老会话，revokeAllByUser 一次性吊销全部密钥")
    void clientCountCapAndRevokeAllByUser() {
        for (int i = 1; i <= SessionKeyManager.MAX_CLIENTS_PER_USER + 2; i++) {
            String cid = "cid-slot-" + i;
            manager.bindOwner(cid, 99L, 60);
            manager.obtainOrCreate(SessionKeyManager.SESSION_SIGN_KEY_PREFIX + cid, 64, 60);
            manager.obtainOrCreate(SessionKeyManager.SESSION_SM4_KEY_PREFIX + cid, 32, 60);
        }

        // 第 1、2 个最老 clientId 已被淘汰清理
        assertFalse(store.containsKey(SessionKeyManager.SESSION_OWNER_KEY_PREFIX + "cid-slot-1"));
        assertFalse(store.containsKey(SessionKeyManager.SESSION_SIGN_KEY_PREFIX + "cid-slot-1"));
        // 最新 clientId 仍有效
        String latest = "cid-slot-" + (SessionKeyManager.MAX_CLIENTS_PER_USER + 2);
        assertTrue(store.containsKey(SessionKeyManager.SESSION_OWNER_KEY_PREFIX + latest));
        assertTrue(store.containsKey(SessionKeyManager.SESSION_SM4_KEY_PREFIX + latest));

        // 强制踢人全量吊销
        manager.revokeAllByUser(99L);
        assertFalse(store.containsKey(SessionKeyManager.SESSION_OWNER_KEY_PREFIX + latest));
        assertFalse(store.containsKey(SessionKeyManager.SESSION_SIGN_KEY_PREFIX + latest));
        assertFalse(store.containsKey(SessionKeyManager.SESSION_SM4_KEY_PREFIX + latest));
    }
}
