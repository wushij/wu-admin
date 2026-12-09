package com.admin.server.platform.security.application;

import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.crypto.SecurityKeyProvider;
import com.admin.server.framework.security.core.util.Sm4GcmUtil;
import com.admin.server.platform.security.infrastructure.persistence.po.SecurityKeyVersionDO;
import com.admin.server.platform.security.infrastructure.persistence.mapper.SecurityKeyVersionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数据加密密钥查询服务。
 *
 * <p>为字段级透明加密提供「按别名 + 版本取密钥」的能力，并在数据库不可用时
 * 优雅回退到配置文件中的静态密钥，保证业务读写不被基础设施故障阻断。</p>
 *
 * <p><b>为什么要本地短缓存：</b>MyBatis TypeHandler 在参数绑定阶段执行，
 * 此时数据库连接已被当前 SQL 占用；如果每次绑定都再发起一次查询去取密钥，
 * 会在连接池上产生自等待。因此这里对「活跃版本号」与「密钥材料」都做 3 秒本地缓存。
 * 缓存必须带过期时间而不能永久有效：密钥被吊销或轮换后，任何节点都要能在数秒内
 * 感知到变化，而不能依赖某个节点主动调用 {@link #evictCache()}。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SecurityKeyQueryService implements SecurityKeyProvider {

    /** 数据库字段加密密钥别名 */
    public static final String ALIAS_DB_STORAGE = SecurityKeyProvider.ALIAS_DB_STORAGE;
    /** 盲索引密钥别名 */
    public static final String ALIAS_SEARCH_INDEX = SecurityKeyProvider.ALIAS_SEARCH_INDEX;

    /** 活跃版本号缓存有效期：3 秒，兼顾轮换及时性与连接池压力 */
    private static final long VERSION_CACHE_TTL_MS = 3_000L;

    /** 密钥状态：已吊销。吊销后即使仍有密文引用该版本，也不得再用它解密 */
    private static final String STATUS_REVOKED = "REVOKED";

    private final SecurityKeyVersionMapper securityKeyVersionMapper;
    private final SecurityCryptoProperties securityCryptoProperties;

    /** 别名 → 活跃版本号缓存 */
    private final ConcurrentHashMap<String, CachedVersion> activeVersionCache = new ConcurrentHashMap<>();
    /** 别名 + 版本 → 明文密钥缓存（带 TTL：吊销与轮换必须在数秒内生效） */
    private final ConcurrentHashMap<String, CachedKeyMaterial> keyMaterialCache = new ConcurrentHashMap<>();
    /** 别名 → 全部可用版本密钥缓存（避免每个加密字段解密都查一次密钥表） */
    private final ConcurrentHashMap<String, CachedUsableKeys> usableKeysCache = new ConcurrentHashMap<>();

    private record CachedVersion(int version, long expireAt) {}

    /** 已解密的单版本密钥，带过期时间 */
    private record CachedKeyMaterial(String keyMaterial, long expireAt) {}

    /** 已解密的可用版本密钥 */
    private record UsableKey(int version, String keyMaterial) {}

    private record CachedUsableKeys(List<UsableKey> keys, long expireAt) {}

    /**
     * 解析指定版本的 16 字节密钥字符串。
     *
     * <p>优先取数据库中的版本化密钥；数据库无该版本时回退到配置文件静态密钥。
     * 数据库密钥材料以 SM4-GCM 密文形式存储，解密所用的平台主密钥即
     * {@code app.security.crypto.db-storage-key}。</p>
     *
     * @param alias   密钥别名
     * @param version 密钥版本号
     * @return 16 字节密钥字符串（Latin-1 可承载完整字节范围）
     */
    public String resolveDataKey16(String alias, int version) {
        String cacheKey = alias + "#" + version;
        long now = System.currentTimeMillis();
        CachedKeyMaterial cached = keyMaterialCache.get(cacheKey);
        if (cached != null && cached.expireAt() > now) {
            return cached.keyMaterial();
        }

        String resolved = null;
        boolean dbFailed = false;
        try {
            SecurityKeyVersionDO record = securityKeyVersionMapper.selectByAliasAndVersion(alias, version);
            // 吊销判定必须放在最前面：即使该记录的密钥材料已被清空，
            // 也不能让流程落进下面的「回退静态密钥」分支，否则吊销形同虚设
            if (record != null && STATUS_REVOKED.equalsIgnoreCase(record.getStatus())) {
                log.warn("[国密密钥] 版本 v{} 已被吊销，拒绝使用 [alias={}]", version, alias);
                keyMaterialCache.remove(cacheKey);
                return null;
            }
            if (record != null && record.getKeyMaterial() != null && !record.getKeyMaterial().isBlank()) {
                resolved = decryptKeyMaterial(record.getKeyMaterial());
            }
        } catch (Exception e) {
            dbFailed = true;
            log.warn("[国密密钥] 读取版本化密钥失败，本次临时回退静态密钥且不写缓存 [alias={}, v={}, reason={}]",
                    alias, version, e.getMessage());
        }

        if (resolved == null || resolved.isEmpty()) {
            resolved = staticFallbackKey(alias);
        }
        // 仅在查库成功时写入短期缓存，防止 DB 瞬断期间将静态回退值固化缓存并绕过版本吊销态
        if (!dbFailed) {
            keyMaterialCache.put(cacheKey, new CachedKeyMaterial(resolved, now + VERSION_CACHE_TTL_MS));
        }
        return resolved;
    }

    /**
     * 解析当前活跃密钥。
     */
    public String resolveActiveDataKey16(String alias) {
        return resolveDataKey16(alias, getActiveKeyVersion(alias));
    }

    /**
     * {@link SecurityKeyProvider} 实现：解析指定版本密钥。
     *
     * <p>与 {@link #resolveDataKey16} 语义相同，仅方法名对齐框架层 SPI 契约。</p>
     */
    @Override
    public String resolveDataKey(String alias, int version) {
        return resolveDataKey16(alias, version);
    }

    /**
     * {@link SecurityKeyProvider} 实现：获取活跃版本号。
     */
    @Override
    public int getActiveKeyVersion(String alias) {
        long now = System.currentTimeMillis();
        CachedVersion cached = activeVersionCache.get(alias);
        if (cached != null && cached.expireAt() > now) {
            return cached.version();
        }
        int version = 1;
        try {
            SecurityKeyVersionDO active = securityKeyVersionMapper.selectActiveByAlias(alias);
            if (active != null && active.getKeyVersion() != null && active.getKeyVersion() > 0) {
                version = active.getKeyVersion();
            }
        } catch (Exception e) {
            log.warn("[国密密钥] 查询活跃版本失败，回退 v1（静态密钥）[alias={}, reason={}]", alias, e.getMessage());
        }
        activeVersionCache.put(alias, new CachedVersion(version, now + VERSION_CACHE_TTL_MS));
        return version;
    }

    /**
     * {@link SecurityKeyProvider} 实现：解析候选密钥列表。
     *
     * <p><b>为什么必须查数据库的历史版本：</b>密钥轮换后，旧密钥通常会被从
     * 配置文件 {@code previous-keys} 中移除、只留在 {@code sys_security_key_version}
     * 表里（标为 DEPRECATED）。若这里只返回「当前版本 + 配置文件历史密钥」，
     * 那些只存在于表里的历史密钥就不会被尝试，旧密文将永久解不开 ——
     * 也就是宣称的「轮换无需迁移存量数据」实际不成立。</p>
     *
     * <p>顺序：指定版本的密钥在前（命中概率最高），随后是表中 ACTIVE/DEPRECATED
     * 的历史版本，最后补充配置文件里的历史密钥（兼容尚未落表的部署）。</p>
     */
    @Override
    public boolean isKeyRevoked(String alias, int version) {
        try {
            SecurityKeyVersionDO record = securityKeyVersionMapper.selectByAliasAndVersion(alias, version);
            if (record != null && STATUS_REVOKED.equalsIgnoreCase(record.getStatus())) {
                keyMaterialCache.remove(alias + "#" + version);
                return true;
            }
        } catch (Exception e) {
            log.warn("[国密密钥] 检查密钥吊销状态失败，按未吊销处理 [alias={}, v={}, reason={}]",
                    alias, version, e.getMessage());
        }
        return false;
    }

    @Override
    public List<String> resolveDataKeyCandidates(String alias, int version) {
        if (isKeyRevoked(alias, version)) {
            log.warn("[国密密钥] 版本 v{} 已被吊销，拒绝返回任何候选密钥 [alias={}]", version, alias);
            return List.of();
        }
        List<String> candidates = new ArrayList<>();
        String primary = resolveDataKey16(alias, version);
        if (primary != null && !primary.isEmpty()) {
            candidates.add(primary);
        }
        // 数据库中的全部可用版本（ACTIVE + DEPRECATED），按版本号倒序
        for (UsableKey usableKey : loadUsableKeys(alias)) {
            if (usableKey.version() == version) {
                // 已在首位，避免重复解密
                continue;
            }
            if (!candidates.contains(usableKey.keyMaterial())) {
                candidates.add(usableKey.keyMaterial());
            }
        }
        for (String previous : staticPreviousKeys(alias)) {
            if (!candidates.contains(previous)) {
                candidates.add(previous);
            }
        }
        return candidates;
    }

    /**
     * 加载别名下全部可用版本的密钥（ACTIVE + DEPRECATED），带本地短缓存。
     *
     * <p><b>为什么必须缓存：</b>字段解密发生在 MyBatis 结果集映射阶段，此时数据库连接
     * 已被当前查询占用；若每条记录、每个加密字段都再查一次密钥表，会在连接池上形成自等待。
     * 缓存期与活跃版本号一致（3 秒），轮换后最多 3 秒内新旧密钥并存，
     * 而候选列表本来就要求新旧并存，不影响正确性。</p>
     *
     * <p>查询失败时不写缓存：否则数据库短暂不可用会让整个缓存期内都只剩静态密钥。</p>
     */
    private List<UsableKey> loadUsableKeys(String alias) {
        long now = System.currentTimeMillis();
        CachedUsableKeys cached = usableKeysCache.get(alias);
        if (cached != null && cached.expireAt() > now) {
            return cached.keys();
        }
        List<UsableKey> keys = new ArrayList<>();
        boolean loaded = false;
        try {
            List<SecurityKeyVersionDO> usable = securityKeyVersionMapper.selectUsableByAlias(alias);
            loaded = true;
            if (usable != null) {
                for (SecurityKeyVersionDO record : usable) {
                    if (record == null || record.getKeyMaterial() == null || record.getKeyMaterial().isBlank()
                            || record.getKeyVersion() == null) {
                        continue;
                    }
                    try {
                        String key = decryptKeyMaterial(record.getKeyMaterial());
                        if (key != null && !key.isEmpty()) {
                            keys.add(new UsableKey(record.getKeyVersion(), key));
                        }
                    } catch (Exception e) {
                        log.warn("[国密密钥] 历史版本密钥解密失败，已跳过 [alias={}, v={}, reason={}]",
                                alias, record.getKeyVersion(), e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            log.warn("[国密密钥] 读取历史版本密钥列表失败，仅使用当前与静态历史密钥 [alias={}, reason={}]",
                    alias, e.getMessage());
        }
        List<UsableKey> snapshot = List.copyOf(keys);
        if (loaded) {
            usableKeysCache.put(alias, new CachedUsableKeys(snapshot, now + VERSION_CACHE_TTL_MS));
        }
        return snapshot;
    }

    /**
     * 清空本地缓存（密钥轮换后调用）。
     */
    public void evictCache() {
        activeVersionCache.clear();
        keyMaterialCache.clear();
        usableKeysCache.clear();
    }

    /**
     * 解密数据库中的密钥材料。
     *
     * <p>密钥材料本身也用 SM4-GCM 加密存储，优先使用独立平台主密钥 {@code master-kek} 解封，
     * 同时兼容存量由 {@code db-storage-key} 封装的密钥材料；这样即使数据库被整体拖走，
     * 攻击者仍需另外拿到配置文件才能还原数据密钥。</p>
     */
    private String decryptKeyMaterial(String cipherText) throws Exception {
        List<String> candidates = securityCryptoProperties.resolveMasterKekCandidates16();
        if (candidates == null || candidates.isEmpty()) {
            String platformKey = securityCryptoProperties.resolveMasterKek16();
            if (platformKey == null || platformKey.isBlank()) {
                platformKey = securityCryptoProperties.resolveDbStorageKey16();
            }
            return Sm4GcmUtil.decryptFromBase64(platformKey, cipherText);
        }
        Exception lastError = null;
        for (String kek : candidates) {
            try {
                return Sm4GcmUtil.decryptFromBase64(kek, cipherText);
            } catch (Exception e) {
                lastError = e;
            }
        }
        throw lastError != null ? lastError : new IllegalStateException("无法解密数据库密钥材料");
    }

    /**
     * 数据库无版本化密钥时，回退到配置文件中的静态密钥。
     *
     * <p>这是升级过渡路径：迁移脚本执行前，所有环境都走静态密钥，
     * 行为与升级前完全一致。</p>
     */
    private String staticFallbackKey(String alias) {
        if (ALIAS_DB_STORAGE.equals(alias)) {
            return securityCryptoProperties.resolveDbStorageKey16();
        }
        if (ALIAS_SEARCH_INDEX.equals(alias)) {
            // 盲索引密钥不走 16 字节归一化，直接返回原值由 HMAC 使用
            return securityCryptoProperties.resolveSearchIndexKey();
        }
        throw new IllegalStateException("未知的密钥别名: " + alias);
    }

    /** 静态历史旧密钥列表 */
    private List<String> staticPreviousKeys(String alias) {
        if (ALIAS_DB_STORAGE.equals(alias)) {
            return securityCryptoProperties.resolvePreviousDbStorageKeys16();
        }
        if (ALIAS_SEARCH_INDEX.equals(alias)) {
            return securityCryptoProperties.resolveSearchIndexPreviousKeys();
        }
        return List.of();
    }
}
