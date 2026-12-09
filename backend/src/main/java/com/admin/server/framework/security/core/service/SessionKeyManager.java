package com.admin.server.framework.security.core.service;

import cn.hutool.core.util.StrUtil;
import com.admin.server.framework.security.core.util.SecureRandomUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 会话密钥的归属登记与存取。
 *
 * <p>客户端标识（clientId）是前端每次加载页面时随机生成的。服务端此前不校验
 * 「这个 clientId 属于谁」：只要知道他人的 clientId，就能在协商接口里覆盖其会话密钥。
 * 若只把覆盖改成「不存在才创建」，又会把他人已存在的密钥原样返回，
 * 从「能重置」恶化成「能读取」，所以两者必须一起解决。</p>
 *
 * <p>这里把 clientId 绑定到登录账号：
 * <ul>
 *   <li>登录成功下发密钥时登记归属；归属发生变化（同一浏览器切换账号）时
 *       清掉前一个账号留下的密钥，重新生成；</li>
 *   <li>登录态协商密钥时校验归属，不一致一律拒绝；</li>
 *   <li>未登录协商只允许「从无到有」，已登记归属的 clientId 不得再被匿名初始化。</li>
 * </ul></p>
 *
 * <p>归属键的存活时间与会话密钥保持一致，由调用方按同一 TTL 续期。</p>
 */
@Component
@RequiredArgsConstructor
public class SessionKeyManager {

    /** 会话签名密钥 Redis 前缀（取值与 ApiSecurityFilter、WebSocketHandshakeInterceptor 一致） */
    public static final String SESSION_SIGN_KEY_PREFIX = "security:session-sign:";
    /** 会话 SM4 加密密钥 Redis 前缀 */
    public static final String SESSION_SM4_KEY_PREFIX = "security:session-sm4:";
    /** 会话密钥归属 Redis 前缀，值为登录用户 ID */
    public static final String SESSION_OWNER_KEY_PREFIX = "security:session-owner:";
    /** 单账号关联会话 clientId 索引有序集合（score 为活跃时间戳），用于限制会话数并全量踢人吊销 */
    public static final String SESSION_USER_CLIENTS_PREFIX = "security:session-user-clients:";
    /** 单账号最多同时持有的会话 clientId 数量（防止换 clientId 在 Redis 无限膨胀 24h 密钥） */
    public static final int MAX_CLIENTS_PER_USER = 10;

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 登录成功后登记会话归属。
     *
     * @param clientId   客户端标识
     * @param userId     登录用户 ID
     * @param ttlMinutes 归属有效期（分钟），应与会话密钥一致
     * @return {@code true} 表示归属与上次登记的不同、前一个账号的密钥已作废，
     *         调用方必须为该 clientId 重新生成密钥
     */
    public boolean bindOwner(String clientId, Long userId, long ttlMinutes) {
        String ownerKey = SESSION_OWNER_KEY_PREFIX + clientId;
        String userIdText = String.valueOf(userId);
        String previous = stringRedisTemplate.opsForValue().get(ownerKey);
        boolean ownerChanged = previous != null && !previous.equals(userIdText);
        if (ownerChanged) {
            // 前一个账号的密钥不能留给新账号复用，否则新账号会直接拿到别人的密钥
            stringRedisTemplate.delete(List.of(
                    SESSION_SIGN_KEY_PREFIX + clientId,
                    SESSION_SM4_KEY_PREFIX + clientId));
        }
        stringRedisTemplate.opsForValue().set(ownerKey, userIdText, ttlMinutes, TimeUnit.MINUTES);
        trackUserClient(userId, clientId, ttlMinutes);
        return ownerChanged;
    }

    /**
     * 登录态协商时校验归属，尚未登记则领取。
     *
     * <p>首次领取用「不存在才写入」保证并发下只有一个账号能成为归属方，
     * 写入失败的请求回读最终值再做比对。</p>
     *
     * @param clientId   客户端标识
     * @param userId     当前登录用户 ID
     * @param ttlMinutes 归属有效期（分钟）
     * @return 归属一致或首次领取成功返回 {@code true}；clientId 已属于其他账号返回 {@code false}
     */
    public boolean claimForLoggedInUser(String clientId, Long userId, long ttlMinutes) {
        String ownerKey = SESSION_OWNER_KEY_PREFIX + clientId;
        String userIdText = String.valueOf(userId);
        String owner = stringRedisTemplate.opsForValue().get(ownerKey);
        if (owner == null) {
            Boolean claimed = stringRedisTemplate.opsForValue()
                    .setIfAbsent(ownerKey, userIdText, ttlMinutes, TimeUnit.MINUTES);
            if (Boolean.TRUE.equals(claimed)) {
                trackUserClient(userId, clientId, ttlMinutes);
                return true;
            }
            // 并发下被其它请求抢先登记，以最终落库的值为准
            boolean matched = userIdText.equals(stringRedisTemplate.opsForValue().get(ownerKey));
            if (matched) {
                trackUserClient(userId, clientId, ttlMinutes);
            }
            return matched;
        }
        if (!userIdText.equals(owner)) {
            return false;
        }
        // 归属一致时续期，避免会话密钥还在、归属记录先过期
        stringRedisTemplate.expire(ownerKey, ttlMinutes, TimeUnit.MINUTES);
        trackUserClient(userId, clientId, ttlMinutes);
        return true;
    }

    /**
     * 判断 clientId 是否已登记归属（即已属于某个登录账号）。
     *
     * @param clientId 客户端标识
     * @return 已登记返回 {@code true}
     */
    public boolean hasOwner(String clientId) {
        return Boolean.TRUE.equals(stringRedisTemplate.hasKey(SESSION_OWNER_KEY_PREFIX + clientId));
    }

    /**
     * 判断 clientId 是否允许由该账号使用。
     *
     * <p>未登记归属（升级前的存量会话）或归属一致时允许；归属其他账号时拒绝。
     * 只读判断，不改动归属有效期，供 WebSocket 握手这类「连接即校验」的场景使用。</p>
     *
     * @param clientId 客户端标识
     * @param userId   当前账号 ID
     * @return 允许使用返回 {@code true}
     */
    public boolean isOwnedBy(String clientId, Long userId) {
        String owner = stringRedisTemplate.opsForValue().get(SESSION_OWNER_KEY_PREFIX + clientId);
        return owner == null || String.valueOf(userId).equals(owner);
    }

    /**
     * 登出时释放归属并作废会话密钥。
     *
     * <p>只清理归属与当前账号一致的记录，避免登出接口被用来删除他人的会话密钥。
     * 清理后该 clientId 的密钥立即失效，不会在 Redis 中残留到自然过期。</p>
     *
     * @param clientId 客户端标识
     * @param userId   当前登出账号 ID
     */
    public void releaseOnLogout(String clientId, Long userId) {
        String ownerKey = SESSION_OWNER_KEY_PREFIX + clientId;
        String owner = stringRedisTemplate.opsForValue().get(ownerKey);
        if (owner == null) {
            return;
        }
        if (!String.valueOf(userId).equals(owner)) {
            // 正常情况下登出请求带的是自己的 clientId；不一致说明有人在借登出接口清理他人会话
            return;
        }
        stringRedisTemplate.delete(List.of(ownerKey,
                SESSION_SIGN_KEY_PREFIX + clientId,
                SESSION_SM4_KEY_PREFIX + clientId));
        try {
            ZSetOperations<String, String> zset = stringRedisTemplate.opsForZSet();
            if (zset != null) {
                zset.remove(SESSION_USER_CLIENTS_PREFIX + userId, clientId);
            }
        } catch (Exception ignored) {
            // 索引清理失败不影响主登出链路
        }
    }

    /**
     * 全量吊销指定账号持有的全部 clientId 会话密钥（用于强退、风控封禁、改密踢人）。
     */
    public void revokeAllByUser(Long userId) {
        if (userId == null) {
            return;
        }
        String indexKey = SESSION_USER_CLIENTS_PREFIX + userId;
        try {
            ZSetOperations<String, String> zset = stringRedisTemplate.opsForZSet();
            if (zset == null) {
                return;
            }
            Set<String> clients = zset.range(indexKey, 0, -1);
            List<String> keysToDelete = new ArrayList<>();
            keysToDelete.add(indexKey);
            if (clients != null) {
                for (String clientId : clients) {
                    if (StrUtil.isNotBlank(clientId)) {
                        keysToDelete.add(SESSION_OWNER_KEY_PREFIX + clientId);
                        keysToDelete.add(SESSION_SIGN_KEY_PREFIX + clientId);
                        keysToDelete.add(SESSION_SM4_KEY_PREFIX + clientId);
                    }
                }
            }
            stringRedisTemplate.delete(keysToDelete);
        } catch (Exception ignored) {
            // 索引不存在或 mock 未配置 ZSET 时静默兼容
        }
    }

    private void trackUserClient(Long userId, String clientId, long ttlMinutes) {
        if (userId == null || StrUtil.isBlank(clientId)) {
            return;
        }
        try {
            ZSetOperations<String, String> zset = stringRedisTemplate.opsForZSet();
            if (zset == null) {
                return;
            }
            String indexKey = SESSION_USER_CLIENTS_PREFIX + userId;
            zset.add(indexKey, clientId, System.currentTimeMillis());
            stringRedisTemplate.expire(indexKey, ttlMinutes, TimeUnit.MINUTES);
            Long total = zset.zCard(indexKey);
            if (total != null && total > MAX_CLIENTS_PER_USER) {
                long removeCount = total - MAX_CLIENTS_PER_USER;
                Set<String> evicted = zset.range(indexKey, 0, removeCount - 1);
                if (evicted != null && !evicted.isEmpty()) {
                    List<String> keysToDelete = new ArrayList<>(evicted.size() * 3);
                    for (String oldClientId : evicted) {
                        keysToDelete.add(SESSION_OWNER_KEY_PREFIX + oldClientId);
                        keysToDelete.add(SESSION_SIGN_KEY_PREFIX + oldClientId);
                        keysToDelete.add(SESSION_SM4_KEY_PREFIX + oldClientId);
                    }
                    stringRedisTemplate.delete(keysToDelete);
                    zset.removeRange(indexKey, 0, removeCount - 1);
                }
            }
        } catch (Exception ignored) {
            // 兼容 mock 或低版本环境，不阻断密钥下发
        }
    }

    /**
     * 读取会话密钥，不存在时才创建。
     *
     * <p>用「不存在才写入」而不是直接覆盖：覆盖会让并发协商的双方拿到不同的密钥，
     * 先拿到密钥的一方随后全部校验失败。密钥由密码学安全随机数生成，
     * 签名密钥与加密密钥各自独立生成，不互相派生。</p>
     *
     * @param redisKey   Redis 键（签名密钥或加密密钥）
     * @param hexLength  密钥长度（十六进制字符数：SM4 密钥 32 位，HMAC-SM3 签名密钥 64 位）
     * @param ttlMinutes 有效期（分钟）
     * @return Redis 中最终生效的密钥
     */
    public String obtainOrCreate(String redisKey, int hexLength, long ttlMinutes) {
        String candidate = SecureRandomUtil.randomHex(hexLength);
        Boolean created = stringRedisTemplate.opsForValue()
                .setIfAbsent(redisKey, candidate, ttlMinutes, TimeUnit.MINUTES);
        if (Boolean.TRUE.equals(created)) {
            return candidate;
        }
        // 并发场景：其它请求已抢先写入，读取最终生效值
        String existing = stringRedisTemplate.opsForValue().get(redisKey);
        if (StrUtil.isNotBlank(existing)) {
            // 命中已有密钥时必须续期：客户端会定期静默调用协商接口来「保活」，
            // 只返回不续期会让密钥在首次创建后的固定时刻准时失效，
            // 表现为第 120 分钟起业务请求突然 403、WebSocket 重连被拒。
            stringRedisTemplate.expire(redisKey, ttlMinutes, TimeUnit.MINUTES);
            return existing;
        }
        // 写入失败与读取之间旧密钥恰好过期：再次用 setIfAbsent 竞态补写，避免两线程互相覆盖
        Boolean retryCreated = stringRedisTemplate.opsForValue()
                .setIfAbsent(redisKey, candidate, ttlMinutes, TimeUnit.MINUTES);
        if (Boolean.TRUE.equals(retryCreated)) {
            return candidate;
        }
        String afterRetry = stringRedisTemplate.opsForValue().get(redisKey);
        if (StrUtil.isNotBlank(afterRetry)) {
            stringRedisTemplate.expire(redisKey, ttlMinutes, TimeUnit.MINUTES);
            return afterRetry;
        }
        stringRedisTemplate.opsForValue().set(redisKey, candidate, ttlMinutes, TimeUnit.MINUTES);
        return candidate;
    }
}
