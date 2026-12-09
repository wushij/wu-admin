package com.admin.server.framework.security.core.crypto;

import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.util.Sm4GcmUtil;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 数据库字段级国密 SM4-GCM 加解密的静态桥接器。
 *
 * <p><b>为什么需要静态桥接：</b>MyBatis 的 {@code TypeHandler} 由 MyBatis 自行实例化，
 * 不经过 Spring 容器，因此拿不到依赖注入。这里用 {@code @PostConstruct}
 * 把 Spring 单例写入静态字段，供 TypeHandler 静态调用。</p>
 *
 * <p><b>密文格式：</b>{@code SM4GCM:v{版本号}:{Base64(IV+Cipher+Tag)}}。
 * 版本号内嵌在密文里，解密时按内嵌版本精准取密钥，因此密钥轮换不需要立即重加密存量数据。</p>
 *
 * <p><b>存量兼容：</b>不以 {@code SM4GCM:} 开头的值一律视为历史明文原样返回。
 * 这样迁移脚本执行前后、字段加密开关切换前后，业务读写都不会中断。</p>
 */
@Slf4j
@Component
public class Sm4CryptoBridge {

    /** 密文前缀 */
    public static final String CIPHER_PREFIX = "SM4GCM:";

    private static SecurityCryptoProperties properties;
    private static SecurityKeyProvider keyQueryService;
    private static Sm4CryptoBridge instance;

    private final SecurityCryptoProperties propertiesInstance;
    private final SecurityKeyProvider keyQueryServiceInstance;

    public Sm4CryptoBridge(SecurityCryptoProperties propertiesInstance,
                           SecurityKeyProvider keyQueryServiceInstance) {
        this.propertiesInstance = propertiesInstance;
        this.keyQueryServiceInstance = keyQueryServiceInstance;
    }

    @PostConstruct
    public void init() {
        properties = this.propertiesInstance;
        keyQueryService = this.keyQueryServiceInstance;
        instance = this;
        log.info("[国密] SM4 字段加密桥接初始化完成 [dbEncryptEnabled={}]",
                properties != null && properties.isDbEncryptEnabled());
    }

    /**
     * 判断给定值是否为加密密文。
     */
    public static boolean isEncrypted(String value) {
        return value != null && value.startsWith(CIPHER_PREFIX);
    }

    /**
     * 判断字段加密是否启用。
     *
     * <p>关闭时 {@link #encrypt(String)} 直接返回原值，读写行为与升级前完全一致，
     * 使该能力可以安全地灰度上线。</p>
     */
    public static boolean isEnabled() {
        return properties != null && properties.isDbEncryptEnabled();
    }

    /**
     * 加密明文字段值。
     *
     * <p>空值、已加密值、未启用加密时均原样返回，保证幂等。</p>
     *
     * @param plainText 明文
     * @return 带版本前缀的密文；或原值
     */
    public static String encrypt(String plainText) {
        if (plainText == null || plainText.isEmpty()) {
            return plainText;
        }
        // 幂等：已经是密文就不再加密，避免重复包裹
        if (isEncrypted(plainText)) {
            return plainText;
        }
        if (!isEnabled()) {
            return plainText;
        }
        if (properties == null) {
            throw new IllegalStateException("[国密字段加密] 桥接未初始化，已按 Fail-Closed 阻断明文落库");
        }
        try {
            int version = instance.resolveActiveVersion();
            String key16 = instance.resolveKey(version);
            String payload = Sm4GcmUtil.encryptToBase64(Sm4GcmUtil.resolveKeyBytes(key16), plainText);
            return CIPHER_PREFIX + "v" + version + ":" + payload;
        } catch (Exception e) {
            // 加密失败绝不能静默落明文，否则敏感数据会以明文写进数据库
            log.error("[国密字段加密] SM4-GCM 加密失败，已阻断明文落库: {}", e.getMessage());
            throw new IllegalStateException("国密字段加密失败，禁止明文落库", e);
        }
    }

    /**
     * 解密字段值。
     *
     * <p>非密文（历史明文）原样返回；密文解密失败时返回 {@code null} 并记录错误日志。
     * 不能返回密文原值：业务层会把 {@code SM4GCM:v1:...} 当成手机号去显示、去发短信，
     * 密文本身也不应出现在接口响应里。返回空值让「这个字段不可用」显式暴露出来，
     * 同时不会因为单个字段损坏导致整条业务记录无法读取
     * （MyBatis-Plus 默认的更新策略会忽略 null 字段，不会把空值写回覆盖密文）。</p>
     *
     * @param storedValue 数据库中读到的值
     * @return 明文；解密失败返回 {@code null}
     */
    public static String decrypt(String storedValue) {
        if (storedValue == null || storedValue.isEmpty()) {
            return storedValue;
        }
        if (!isEncrypted(storedValue)) {
            // 存量明文，透明放行
            return storedValue;
        }
        if (properties == null) {
            log.error("[国密字段加密] 桥接未初始化，无法解密字段，已按 Fail-Closed 返回空值");
            return null;
        }

        String remainder = storedValue.substring(CIPHER_PREFIX.length());
        Integer embeddedVersion = null;
        String payload = remainder;

        // 解析可选的内嵌版本号 v{ver}:
        if (remainder.startsWith("v")) {
            int colonIdx = remainder.indexOf(':');
            if (colonIdx > 1 && colonIdx <= 10) {
                String verPart = remainder.substring(1, colonIdx);
                if (verPart.chars().allMatch(Character::isDigit) && !"0".equals(verPart)) {
                    embeddedVersion = Integer.parseInt(verPart);
                    payload = remainder.substring(colonIdx + 1);
                }
            }
        }
        if (payload.isEmpty()) {
            log.error("[国密字段加密] 密文缺少载荷，已按 Fail-Closed 返回空值");
            return null;
        }

        int version = embeddedVersion != null ? embeddedVersion : instance.resolveActiveVersion();
        Exception last = null;

        // 首选密钥：密文内嵌版本对应的密钥。密钥材料有本地缓存，正常路径不会产生数据库查询。
        String primary = instance.resolveKey(version);
        if (primary != null && !primary.isBlank()) {
            try {
                return Sm4GcmUtil.decryptFromBase64(Sm4GcmUtil.resolveKeyBytes(primary), payload);
            } catch (Exception e) {
                // GCM 认证失败说明密钥不匹配，继续尝试其它候选
                last = e;
            }
        }

        // 若密文明确声明了版本号且该版本已被吊销，必须立即短路拒绝：
        // 绝不允许回退到候选列表或配置文件的 previous-keys，避免通过静态旧密钥绕过吊销控制。
        if (embeddedVersion != null && instance.isVersionRevoked(embeddedVersion)) {
            log.warn("[国密字段加密] 密文引用的密钥版本 v{} 已被吊销，按 Fail-Closed 拒绝解密", embeddedVersion);
            return null;
        }

        // 兜底：只在首选密钥解不开且版本未被吊销时才加载候选列表（轮换过渡期，或密文来自更早的版本）
        Set<String> candidates = new LinkedHashSet<>();
        candidates.addAll(instance.resolveKeyCandidates(version));
        candidates.addAll(properties.resolvePreviousDbStorageKeys16());
        for (String key16 : candidates) {
            if (key16 == null || key16.isBlank() || key16.equals(primary)) {
                continue;
            }
            try {
                return Sm4GcmUtil.decryptFromBase64(Sm4GcmUtil.resolveKeyBytes(key16), payload);
            } catch (Exception e) {
                last = e;
            }
        }
        log.error("[国密字段加密] 所有候选密钥解密失败，已按 Fail-Closed 返回空值，避免把密文当明文使用 [msg={}]",
                last != null ? last.getMessage() : "无可用密钥");
        return null;
    }

    /**
     * 解析活跃密钥版本。
     *
     * <p>走密钥查询服务，数据库中存在版本化密钥时返回其版本号；
     * 否则返回 1（对应配置文件中的静态密钥），与升级前行为一致。</p>
     */
    private int resolveActiveVersion() {
        if (keyQueryService != null) {
            try {
                return keyQueryService.getActiveKeyVersion(SecurityKeyProvider.ALIAS_DB_STORAGE);
            } catch (Exception e) {
                log.debug("[国密字段加密] 查询活跃版本失败，回退 v1: {}", e.getMessage());
            }
        }
        return 1;
    }

    /** 解析指定版本的密钥字符串 */
    private String resolveKey(int version) {
        if (keyQueryService != null) {
            try {
                return keyQueryService.resolveDataKey(SecurityKeyProvider.ALIAS_DB_STORAGE, version);
            } catch (Exception e) {
                log.debug("[国密字段加密] 查询版本化密钥失败，回退静态密钥: {}", e.getMessage());
            }
        }
        return properties.resolveDbStorageKey16();
    }

    /** 解析指定版本的候选密钥列表 */
    private List<String> resolveKeyCandidates(int version) {
        if (keyQueryService != null) {
            try {
                return keyQueryService.resolveDataKeyCandidates(SecurityKeyProvider.ALIAS_DB_STORAGE, version);
            } catch (Exception e) {
                log.debug("[国密字段加密] 查询候选密钥失败，回退静态密钥: {}", e.getMessage());
            }
        }
        return List.of(properties.resolveDbStorageKey16());
    }

    /** 判断指定版本密钥是否已被吊销 */
    private boolean isVersionRevoked(int version) {
        if (keyQueryService != null) {
            try {
                return keyQueryService.isKeyRevoked(SecurityKeyProvider.ALIAS_DB_STORAGE, version);
            } catch (Exception e) {
                log.debug("[国密字段加密] 检查版本 v{} 吊销状态失败: {}", version, e.getMessage());
            }
        }
        return false;
    }
}
