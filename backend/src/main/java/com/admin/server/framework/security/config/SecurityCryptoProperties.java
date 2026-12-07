package com.admin.server.framework.security.config;

import com.admin.server.framework.security.core.util.Sm2Util;
import com.admin.server.framework.security.core.util.Sm3HmacUtil;
import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 国密加密体系静态配置与启动期强校验。
 *
 * <p>与运行时开关（{@code sys_config_group} 中 security 分组的 JSON）分工明确：
 * <ul>
 *   <li>本类承载<b>服务端专属的长期密钥</b>：数据库字段加密密钥、盲索引密钥、SM2 托管密钥对；</li>
 *   <li>运行时开关只控制「是否启用」，不再承载密钥材料。</li>
 * </ul></p>
 *
 * <p><b>生产环境启动期强校验：</b>prod profile 下任一密钥缺失或长度不足 16 字节，
 * 直接抛出异常拒绝启动。这是为了避免「配置漏填 → 静默降级为明文存储」这类
 * 只有等数据泄露后才会被发现的问题。开发与测试环境允许使用配置文件中的演示值，
 * 但会在启动日志中显式打印告警。</p>
 */
@Slf4j
@Data
@Configuration
@ConfigurationProperties(prefix = "app.security.crypto")
public class SecurityCryptoProperties {

    /** 密钥长度下限（字节）。SM4 要求 16 字节，盲索引 HMAC 密钥同样不应低于该值 */
    private static final int MIN_KEY_BYTES = 16;

    /**
     * 数据库敏感字段加密密钥（生产必填：WU_SECURITY_DB_STORAGE_KEY）。
     * <p>用于手机号、邮箱等 PII 字段的 SM4-GCM 落库加密。</p>
     */
    private String dbStorageKey;

    /**
     * 数据库加密历史旧密钥列表，用于静态密钥轮换过渡期解密历史密文。
     */
    private List<String> dbStoragePreviousKeys;

    /**
     * SM3-HMAC 盲索引密钥（生产必填：WU_SECURITY_SEARCH_INDEX_KEY）。
     * <p>用于生成不可逆的确定性哈希，使加密后的手机号/邮箱仍能精确检索。</p>
     */
    private String searchIndexKey;

    /** 盲索引历史旧密钥列表，用于密钥轮换过渡期双密钥同时匹配 */
    private List<String> searchIndexPreviousKeys;

    /**
     * 文件落盘加密密钥（生产必填：WU_SECURITY_FILE_STORAGE_KEY）。
     * <p>用于上传文件在对象存储/本地磁盘上的 SM4-CTR 流式加密。
     * 一密钥一用途，严禁复用 {@link #dbStorageKey}，避免同一密钥同时暴露在
     * 数据库字段与对象存储两个攻击面上。</p>
     */
    private String fileStorageKey;

    /**
     * 是否启用文件落盘加密。
     * <p>默认关闭以保证升级过程可回滚：关闭时装饰器完全透传，读写行为与升级前一致。
     * 开启后新上传文件带 32 字节头部以 SM4-CTR 密文落盘；存量明文文件由魔数嗅探
     * 透明兼容，无需数据迁移。</p>
     */
    private boolean fileEncryptEnabled = false;

    /** SM2 托管密钥对配置 */
    private Sm2Properties sm2 = new Sm2Properties();

    /**
     * 是否启用数据库字段加密。
     * <p>默认关闭以保证升级过程可回滚：先跑迁移脚本回填密文，再把该开关打开。
     * 关闭时 TypeHandler 只做透明透传，读写行为与升级前完全一致。</p>
     */
    private boolean dbEncryptEnabled = false;

    private Environment environment;

    public SecurityCryptoProperties(Environment environment) {
        this.environment = environment;
    }

    /**
     * 启动期强校验。
     *
     * <p>只校验「已启用」的能力：如果数据库字段加密没有开启，就不强制要求 dbStorageKey，
     * 避免影响尚未准备好密钥的部署环境。但一旦开启，密钥必须存在且足够强。</p>
     *
     * <p>方法声明为 public 以便跨包的部署前校验测试直接调用，
     * 生产环境由 Spring 在 {@code @PostConstruct} 阶段自动执行。</p>
     */
    @PostConstruct
    public void validateOnStartup() {
        boolean prod = isProdProfile();
        if (dbEncryptEnabled) {
            requireKey(dbStorageKey, "app.security.crypto.db-storage-key", "WU_SECURITY_DB_STORAGE_KEY", prod);
        }
        requireKey(searchIndexKey, "app.security.crypto.search-index-key", "WU_SECURITY_SEARCH_INDEX_KEY", prod);
        if (fileEncryptEnabled) {
            requireKey(fileStorageKey, "app.security.crypto.file-storage-key", "WU_SECURITY_FILE_STORAGE_KEY", prod);
            // 长度校验必须做：SM4 只接受 16 字节，弱密钥或空密钥会让上传在运行期才失败
            if (fileStorageKey != null && !fileStorageKey.isBlank()) {
                requireKey16(fileStorageKey, "文件落盘加密密钥长度不足 16 字节");
            }
        }

        String priv = sm2.getPrivateKey();
        requireKey(priv, "app.security.crypto.sm2.private-key", "WU_SECURITY_SM2_PRIVATE_KEY", prod);

        // 私钥存在时校验格式，并从私钥推导公钥做一致性比对
        if (priv != null && !priv.isBlank()) {
            String derivedPub;
            try {
                derivedPub = derivePublicKeyHex(priv.trim());
            } catch (Exception e) {
                throw new IllegalStateException(
                        "app.security.crypto.sm2.private-key 格式非法，无法解析为 SM2 私钥: " + e.getMessage(), e);
            }
            String configuredPub = sm2.getPublicKey();
            if (configuredPub != null && !configuredPub.isBlank()) {
                String normalized;
                try {
                    normalized = Sm2Util.normalizePublicKeyHex(configuredPub.trim());
                } catch (Exception e) {
                    throw new IllegalStateException(
                            "app.security.crypto.sm2.public-key 格式非法: " + e.getMessage(), e);
                }
                if (!derivedPub.equalsIgnoreCase(normalized)) {
                    throw new IllegalStateException(
                            "app.security.crypto.sm2.public-key 与 private-key 推导出的公钥不一致，拒绝启动");
                }
                sm2.setPublicKey(normalized);
            } else {
                // 未显式配置公钥时自动推导，避免下游各处重复推导
                sm2.setPublicKey(derivedPub);
            }
        }

        if (sm2.getKeyVersion() <= 0) {
            throw new IllegalStateException("app.security.crypto.sm2.key-version 必须为正整数");
        }
        if (sm2.getPreviousPrivateKeys() != null) {
            for (Map.Entry<Integer, String> entry : sm2.getPreviousPrivateKeys().entrySet()) {
                Integer ver = entry.getKey();
                if (ver == null || ver <= 0) {
                    throw new IllegalStateException("sm2.previous-private-keys 存在非法密钥版本号: " + ver);
                }
                if (entry.getValue() == null || entry.getValue().isBlank()) {
                    throw new IllegalStateException("sm2.previous-private-keys[v" + ver + "] 私钥不能为空");
                }
                try {
                    derivePublicKeyHex(entry.getValue().trim());
                } catch (Exception e) {
                    throw new IllegalStateException(
                            "sm2.previous-private-keys[v" + ver + "] 私钥格式非法: " + e.getMessage(), e);
                }
            }
        }

        if (prod) {
            log.info("[国密] 启动期密钥校验通过 [dbEncryptEnabled={}, sm2KeyVersion={}]",
                    dbEncryptEnabled, sm2.getKeyVersion());
        } else {
            log.warn("[国密] 当前非 prod 环境，使用配置文件中的演示密钥；生产部署必须通过环境变量注入随机密钥");
        }
    }

    /** 是否为 prod profile */
    public boolean isProdProfile() {
        return environment != null && environment.acceptsProfiles(Profiles.of("prod"));
    }

    /**
     * 获取严格 16 字节的数据库存储加密密钥字符串。
     *
     * <p>归一化规则：恰好 16 字节直接使用；超过 16 字节取 SM3 杂凑前 16 字节
     * （Latin-1 单字节映射，保证字节不丢熵）；不足 16 字节拒绝。</p>
     */
    public String resolveDbStorageKey16() {
        return requireKey16(dbStorageKey,
                "缺少国密数据库字段加密密钥：请配置 app.security.crypto.db-storage-key，生产通过环境变量 WU_SECURITY_DB_STORAGE_KEY 注入");
    }

    /** 解析历史数据库加密旧密钥列表（归一化为 16 字节） */
    public List<String> resolvePreviousDbStorageKeys16() {
        if (dbStoragePreviousKeys == null || dbStoragePreviousKeys.isEmpty()) {
            return List.of();
        }
        return dbStoragePreviousKeys.stream()
                .filter(k -> k != null && !k.isBlank())
                .map(k -> requireKey16(k, "历史数据库加密密钥无效"))
                .toList();
    }

    /** 获取盲索引主密钥（原样返回，HMAC 密钥长度由 HMAC 自身处理） */
    public String resolveSearchIndexKey() {
        if (searchIndexKey == null || searchIndexKey.isBlank()) {
            throw new IllegalStateException("缺少国密盲索引密钥：请配置 app.security.crypto.search-index-key，"
                    + "生产通过环境变量 WU_SECURITY_SEARCH_INDEX_KEY 注入");
        }
        return searchIndexKey.trim();
    }

    /**
     * 安静版盲索引密钥读取：仅用于「是否已配置」这类状态展示。
     *
     * <p>与 {@link #resolveSearchIndexKey()} 的区别是不抛异常。
     * 公开接口（如 /auth/config）需要告知前端盲索引是否可用，
     * 但绝不能因为缺密钥就让整个配置接口 500，因此走这个版本。</p>
     *
     * @return 已配置的密钥；未配置返回空串
     */
    public String resolveSearchIndexKeyQuietly() {
        return searchIndexKey == null ? "" : searchIndexKey.trim();
    }

    /** 获取盲索引历史旧密钥列表 */
    public List<String> resolveSearchIndexPreviousKeys() {
        if (searchIndexPreviousKeys == null || searchIndexPreviousKeys.isEmpty()) {
            return List.of();
        }
        return searchIndexPreviousKeys.stream()
                .filter(k -> k != null && !k.isBlank())
                .map(String::trim)
                .toList();
    }

    /**
     * 获取严格 16 字节的文件落盘加密密钥字符串。
     *
     * <p>归一化规则与数据库字段密钥一致：恰好 16 字节直接使用；超过 16 字节取
     * SM3 杂凑前 16 字节；不足 16 字节拒绝。文件装饰器在每次上传时调用，
     * 密钥不可用时按 Fail-Closed 拒绝明文落盘。</p>
     */
    public String resolveFileStorageKey16() {
        return requireKey16(fileStorageKey,
                "缺少国密文件落盘加密密钥：请配置 app.security.crypto.file-storage-key，"
                        + "生产通过环境变量 WU_SECURITY_FILE_STORAGE_KEY 注入");
    }

    /** 当前活跃 SM2 公钥（启动期已归一化为 130 位未压缩 hex） */
    public String getActiveSm2PublicKey() {
        return sm2.getPublicKey();
    }

    /** 当前活跃 SM2 私钥 */
    public String getActiveSm2PrivateKey() {
        return sm2.getPrivateKey();
    }

    /** 按版本号解析 SM2 私钥，支持轮换过渡期使用历史私钥解密 */
    public String resolveSm2PrivateKey(int version) {
        int activeVersion = sm2.getKeyVersion();
        if (version == activeVersion) {
            String priv = sm2.getPrivateKey();
            if (priv == null || priv.isBlank()) {
                throw new IllegalStateException("服务端未配置 SM2 私钥，无法解密数字信封");
            }
            return priv.trim();
        }
        Map<Integer, String> previous = sm2.getPreviousPrivateKeys();
        if (previous != null) {
            String prev = previous.get(version);
            if (prev != null && !prev.isBlank()) {
                return prev.trim();
            }
        }
        throw new Sm2KeyVersionMismatchException(
                "客户端使用的 SM2 公钥版本 v" + version + " 已失效，请刷新页面重新获取公钥");
    }

    /** 从私钥推导未压缩公钥 hex */
    private String derivePublicKeyHex(String privateKeyHex) {
        return toUncompressedHex(Sm2Util.derivePublicKeyHex(privateKeyHex));
    }

    /** 归一化为 130 位小写未压缩 hex（04 开头） */
    private String toUncompressedHex(String publicKeyHex) {
        return Sm2Util.normalizePublicKeyHex(publicKeyHex);
    }

    /** 通用密钥存在性校验 */
    private void requireKey(String value, String configKey, String envName, boolean prod) {
        if (value != null && !value.isBlank()) {
            return;
        }
        String message = "缺少国密密钥配置 " + configKey + "，请通过环境变量 " + envName + " 注入";
        if (prod) {
            throw new IllegalStateException(message + "（生产环境禁止使用内置默认值）");
        }
        log.warn("[国密] {}（当前非 prod，仅记录告警）", message);
    }

    /** 归一化为严格 16 字节密钥 */
    private String requireKey16(String rawKey, String missingHint) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new IllegalStateException(missingHint);
        }
        String trimmed = rawKey.trim();
        byte[] rawBytes = trimmed.getBytes(StandardCharsets.UTF_8);
        if (rawBytes.length == MIN_KEY_BYTES) {
            return trimmed;
        }
        if (rawBytes.length > MIN_KEY_BYTES) {
            // 超长密钥统一用 SM3 杂凑压缩到 16 字节，避免 BC 静默截断带来的熵损失
            byte[] hash = Sm3HmacUtil.fromHex(Sm3HmacUtil.digestHex(trimmed));
            byte[] key16 = new byte[MIN_KEY_BYTES];
            System.arraycopy(hash, 0, key16, 0, MIN_KEY_BYTES);
            return new String(key16, StandardCharsets.ISO_8859_1);
        }
        throw new IllegalStateException(
                "国密密钥长度不足 " + MIN_KEY_BYTES + " 字节（当前 " + rawBytes.length + " 字节），禁止使用弱密钥");
    }

    /** SM2 密钥版本失配异常：客户端需要刷新公钥后重试 */
    public static class Sm2KeyVersionMismatchException extends RuntimeException {
        public Sm2KeyVersionMismatchException(String message) {
            super(message);
        }
    }

    @Data
    public static class Sm2Properties {
        /** 当前活跃 SM2 密钥版本号（正整数，随公钥同步下发） */
        private int keyVersion = 1;
        /** 当前活跃 SM2 私钥（64 位 Hex） */
        private String privateKey;
        /** 当前活跃 SM2 公钥（可选显式配置，留空时自动从私钥推导） */
        private String publicKey;
        /** 历史轮换旧私钥映射（key=版本号, value=64位Hex私钥），用于平滑轮换窗口期解密 */
        private Map<Integer, String> previousPrivateKeys = new LinkedHashMap<>();
        /** SM2 信封时间窗口（毫秒，默认 5 分钟） */
        private long envelopeTtlMs = 5 * 60 * 1000L;
    }
}
