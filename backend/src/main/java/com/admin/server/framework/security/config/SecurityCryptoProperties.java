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

    /** 系统配置敏感字段加密密钥的领域分离派生盐（未单独配置 configStorageKey 时使用） */
    private static final String CONFIG_KEY_DERIVE_SALT = "WuAdmin#SysConfigSecret@2026";

    /** 开发环境内置演示密钥黑名单：生产环境严禁使用任何内置演示密钥 */
    private static final java.util.Set<String> DEV_DEMO_KEYS = java.util.Set.of(
            "dev-db-key-16byte",
            "dev-search-index-key-for-local-only",
            "dev-file-storage-key-2026",
            "dev-ai-model-key-for-local-only",
            "f3e950599fae0ad30cd295371d4c5e824ef7bb8ca57759fd9bb06d5cc842b24a"
    );

    /**
     * 平台主密钥加密密钥 KEK（WU_SECURITY_MASTER_KEK，可选）。
     * <p>专用于封装/解封 {@code sys_security_key_version.key_material} 中的数据密钥，
     * 避免与 {@link #dbStorageKey} 混用；未配置时平滑回退 {@link #dbStorageKey} 兼容存量部署。</p>
     */
    private String masterKek;

    /**
     * 系统配置分组敏感字段加密密钥（WU_SECURITY_CONFIG_STORAGE_KEY，可选）。
     * <p>专用于加密 {@code sys_config_group} 中的支付私钥、云 AK/SK、SMTP 密码等敏感字段；
     * 未配置时通过 SM3-HMAC 领域分离派生独立子密钥，不与业务数据密钥直接复用。</p>
     */
    private String configStorageKey;

    /** 系统配置加密历史旧密钥列表，用于密钥轮换过渡期平滑解密 */
    private List<String> configStoragePreviousKeys;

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
     * AI 模型 API Key 的落库加密密钥（WU_SECURITY_AI_MODEL_KEY）。
     * <p>只用于加密 AI 模块保存的第三方模型密钥，与数据库字段密钥、文件密钥互不复用。
     * 它不是启动必填项：未配置时只是无法新增或修改 AI 模型的 API Key，
     * 不应因此让整个管理后台（包括不使用 AI 助手的部署）无法启动。</p>
     */
    private String aiModelKey;

    /**
     * 是否启用文件落盘加密。
     * <p>默认开启：装饰器始终装配，存量明文文件由魔数嗅探兼容，开启不需要数据迁移；
     * 关闭只会让新上传文件静默落明文，因此只在需要回滚时显式关闭。
     * 开启后新上传文件带 32 字节头部以 SM4-CTR 密文落盘。</p>
     */
    private boolean fileEncryptEnabled = true;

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
        if (masterKek != null && !masterKek.isBlank()) {
            requireKey16(masterKek, "平台主密钥 master-kek 长度不足 16 字节");
        }
        if (configStorageKey != null && !configStorageKey.isBlank()) {
            requireKey16(configStorageKey, "系统配置加密密钥 config-storage-key 长度不足 16 字节");
        }
        if (aiModelKey != null && !aiModelKey.isBlank()) {
            requireKey16(aiModelKey, "AI 模型密钥加密密钥 ai-model-key 长度不足 16 字节");
        }

        String priv = sm2.getPrivateKey();
        requireKey(priv, "app.security.crypto.sm2.private-key", "WU_SECURITY_SM2_PRIVATE_KEY", prod);

        // 日志链锚签名专用私钥是可选项：配置了才校验格式与版本号，留空时链锚沿用解密私钥签名
        String signPriv = sm2.getSignPrivateKey();
        if (signPriv != null && !signPriv.isBlank()) {
            try {
                derivePublicKeyHex(signPriv.trim());
            } catch (Exception e) {
                throw new IllegalStateException(
                        "app.security.crypto.sm2.sign-private-key 格式非法，无法解析为 SM2 私钥: " + e.getMessage(), e);
            }
            if (sm2.getSignKeyVersion() <= 0) {
                throw new IllegalStateException("app.security.crypto.sm2.sign-key-version 必须为正整数");
            }
        }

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
            validateProdKeyHygiene();
            log.info("[国密] 启动期密钥校验通过 [dbEncryptEnabled={}, sm2KeyVersion={}]",
                    dbEncryptEnabled, sm2.getKeyVersion());
        } else {
            log.warn("[国密] 当前非 prod 环境，使用配置文件中的演示密钥；生产部署必须通过环境变量注入随机密钥");
        }
    }

    /**
     * 解析平台主密钥 KEK（16 字节）。
     * <p>优先使用独立配置的 {@code master-kek}；未配置时兼容回退至 {@code db-storage-key}。</p>
     */
    public String resolveMasterKek16() {
        if (masterKek != null && !masterKek.isBlank()) {
            return requireKey16(masterKek, "平台主密钥 master-kek 无效");
        }
        return resolveDbStorageKey16();
    }

    /**
     * 解析平台主密钥 KEK 候选列表（用于解封存量 {@code key_material}）。
     * <p>先尝试独立 {@code master-kek}，再兼容存量由 {@code db-storage-key} 封装的密钥材料。</p>
     */
    public List<String> resolveMasterKekCandidates16() {
        List<String> candidates = new java.util.ArrayList<>();
        if (masterKek != null && !masterKek.isBlank()) {
            candidates.add(requireKey16(masterKek, "平台主密钥 master-kek 无效"));
        }
        if (dbStorageKey != null && !dbStorageKey.isBlank()) {
            String dbKey16 = requireKey16(dbStorageKey, "数据库字段加密密钥无效");
            if (!candidates.contains(dbKey16)) {
                candidates.add(dbKey16);
            }
        }
        for (String prev : resolvePreviousDbStorageKeys16()) {
            if (!candidates.contains(prev)) {
                candidates.add(prev);
            }
        }
        return candidates;
    }

    /**
     * 安静版系统配置敏感字段加密密钥（16 字节）。
     * <p>优先使用独立配置的 {@code config-storage-key}；未配置时基于 {@code master-kek} 或
     * {@code db-storage-key} 通过 SM3-HMAC 领域分离派生独立子密钥；若均未配置则返回 null。</p>
     */
    public String resolveConfigStorageKey16Quietly() {
        if (configStorageKey != null && !configStorageKey.isBlank()) {
            return requireKey16(configStorageKey, "系统配置加密密钥无效");
        }
        String baseKey = resolveFirstAvailableBaseKeyQuietly();
        if (baseKey == null) {
            return null;
        }
        return deriveDomainSubKey16(baseKey, CONFIG_KEY_DERIVE_SALT);
    }

    /**
     * 解析系统配置解密候选密钥列表（主密钥在前，历史旧密钥及派生兼容密钥在后）。
     */
    public List<String> resolveConfigStorageDecryptCandidates16() {
        List<String> candidates = new java.util.ArrayList<>();
        String primary = resolveConfigStorageKey16Quietly();
        if (primary != null) {
            candidates.add(primary);
        }
        if (configStoragePreviousKeys != null) {
            for (String prev : configStoragePreviousKeys) {
                if (prev != null && !prev.isBlank()) {
                    String k16 = requireKey16(prev, "系统配置历史加密密钥无效");
                    if (!candidates.contains(k16)) {
                        candidates.add(k16);
                    }
                }
            }
        }
        // 若部署方后来新增了独立 configStorageKey 或 masterKek，保留基于 dbStorageKey / 历史 db 密钥派生的候选以兼容存量密文
        if (masterKek != null && !masterKek.isBlank()) {
            String derivedFromKek = deriveDomainSubKey16(masterKek.trim(), CONFIG_KEY_DERIVE_SALT);
            if (!candidates.contains(derivedFromKek)) {
                candidates.add(derivedFromKek);
            }
        }
        if (dbStorageKey != null && !dbStorageKey.isBlank()) {
            String derivedFromDb = deriveDomainSubKey16(dbStorageKey.trim(), CONFIG_KEY_DERIVE_SALT);
            if (!candidates.contains(derivedFromDb)) {
                candidates.add(derivedFromDb);
            }
        }
        if (dbStoragePreviousKeys != null) {
            for (String prevDb : dbStoragePreviousKeys) {
                if (prevDb != null && !prevDb.isBlank()) {
                    String derived = deriveDomainSubKey16(prevDb.trim(), CONFIG_KEY_DERIVE_SALT);
                    if (!candidates.contains(derived)) {
                        candidates.add(derived);
                    }
                }
            }
        }
        return candidates;
    }

    /** 生产环境密钥卫生校验：禁止使用内置开发演示密钥，禁止核心密钥互相复用 */
    private void validateProdKeyHygiene() {
        Map<String, String> namedKeys = new LinkedHashMap<>();
        putIfPresent(namedKeys, "app.security.crypto.master-kek", masterKek);
        putIfPresent(namedKeys, "app.security.crypto.config-storage-key", configStorageKey);
        putIfPresent(namedKeys, "app.security.crypto.db-storage-key", dbStorageKey);
        putIfPresent(namedKeys, "app.security.crypto.search-index-key", searchIndexKey);
        putIfPresent(namedKeys, "app.security.crypto.file-storage-key", fileStorageKey);
        putIfPresent(namedKeys, "app.security.crypto.ai-model-key", aiModelKey);
        putIfPresent(namedKeys, "app.security.crypto.sm2.private-key", sm2.getPrivateKey());
        putIfPresent(namedKeys, "app.security.crypto.sm2.sign-private-key", sm2.getSignPrivateKey());

        Map<String, String> seenValueToKeyName = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : namedKeys.entrySet()) {
            String name = entry.getKey();
            String val = entry.getValue();
            if (DEV_DEMO_KEYS.contains(val) || DEV_DEMO_KEYS.contains(val.toLowerCase(java.util.Locale.ROOT))) {
                throw new IllegalStateException(
                        "生产环境禁止使用内置开发演示密钥: " + name + "，请通过环境变量或外置配置注入全新随机密钥");
            }
            String normalizedVal = name.contains(".sm2.") ? val.toLowerCase(java.util.Locale.ROOT) : val;
            String previousOwner = seenValueToKeyName.putIfAbsent(normalizedVal, name);
            if (previousOwner != null) {
                throw new IllegalStateException(
                        "生产环境禁止密钥复用：" + name + " 与 " + previousOwner + " 不得配置为相同值，请保证一密钥一用途");
            }
        }
    }

    private void putIfPresent(Map<String, String> target, String name, String value) {
        if (value != null && !value.isBlank()) {
            target.put(name, value.trim());
        }
    }

    private String resolveFirstAvailableBaseKeyQuietly() {
        if (masterKek != null && !masterKek.isBlank()) {
            return masterKek.trim();
        }
        if (dbStorageKey != null && !dbStorageKey.isBlank()) {
            return dbStorageKey.trim();
        }
        return null;
    }

    private String deriveDomainSubKey16(String baseKey, String domainSalt) {
        byte[] mac = Sm3HmacUtil.hmac(
                baseKey.getBytes(StandardCharsets.UTF_8),
                domainSalt.getBytes(StandardCharsets.UTF_8));
        byte[] key16 = new byte[MIN_KEY_BYTES];
        System.arraycopy(mac, 0, key16, 0, MIN_KEY_BYTES);
        return new String(key16, StandardCharsets.ISO_8859_1);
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

    /**
     * 安静版文件加密密钥读取：未配置或配置非法时返回 {@code null}，不抛异常。
     *
     * <p>用于「关闭加密开关但仍需读取存量加密文件」的装配路径：此时密钥缺失或非法
     * 不应阻断明文文件的读写，只应让加密文件读不出来（由装饰器给出明确异常）。
     * 注意返回值必须与 {@link #resolveFileStorageKey16()} 完全一致——落盘密钥的派生
     * 口径一旦改变，存量加密文件就无法解密。</p>
     */
    public String resolveFileStorageKey16Quietly() {
        if (fileStorageKey == null || fileStorageKey.isBlank()) {
            return null;
        }
        try {
            return requireKey16(fileStorageKey, "文件落盘加密密钥无效");
        } catch (IllegalStateException e) {
            log.warn("[国密] {}，关闭加密状态下仍可读写明文文件，但无法解密存量加密文件", e.getMessage());
            return null;
        }
    }

    /**
     * 解析 AI 模型密钥加密密钥（归一化为严格 16 字节）。
     *
     * <p>与其它密钥不同，这里未配置时安静返回 {@code null} 而不是抛异常：
     * 是否允许继续由调用方决定——保存新的 API Key 必须拒绝，
     * 解密存量数据则沿用历史密钥。</p>
     *
     * @return 16 字节密钥字符串；未配置返回 {@code null}
     * @throws IllegalStateException 已配置但长度不足 16 字节
     */
    public String resolveAiModelKey16() {
        if (aiModelKey == null || aiModelKey.isBlank()) {
            return null;
        }
        return requireKey16(aiModelKey, "AI 模型密钥加密密钥无效");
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

    /**
     * 日志链锚签名密钥。
     *
     * @param keyVersion    写入链锚记录的密钥版本号
     * @param privateKeyHex 64 位 Hex 私钥
     * @param dedicated     是否为签名专用私钥（{@code false} 表示沿用解密私钥）
     */
    public record Sm2SigningKey(int keyVersion, String privateKeyHex, boolean dedicated) {}

    /**
     * 解析日志链锚签名密钥。
     *
     * <p>加解密与签名应当分用密钥：解密私钥处理的是攻击者可控的密文，
     * 链锚签名则用于证明日志未被篡改，两者共用一把私钥会放大私钥泄露的影响面。
     * 配置了专用签名私钥就用它；没有配置时沿用解密私钥，保持未分用的旧部署行为不变。</p>
     *
     * @return 签名密钥
     * @throws IllegalStateException 两把私钥都未配置
     */
    public Sm2SigningKey resolveSm2SigningKey() {
        String signPriv = sm2.getSignPrivateKey();
        if (signPriv != null && !signPriv.isBlank()) {
            return new Sm2SigningKey(sm2.getSignKeyVersion(), signPriv.trim(), true);
        }
        String active = sm2.getPrivateKey();
        if (active == null || active.isBlank()) {
            throw new IllegalStateException("服务端未配置 SM2 私钥，无法生成链锚签章");
        }
        return new Sm2SigningKey(sm2.getKeyVersion(), active.trim(), false);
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
        /**
         * 日志链锚签名专用私钥（64 位 Hex，可选）。
         * 配置后链锚用它签名，不再使用解密私钥；留空时沿用解密私钥。
         */
        private String signPrivateKey;
        /** 日志链锚签名专用密钥的版本号（正整数），写入链锚记录，验签时据此定位公钥 */
        private int signKeyVersion = 1;
        /** SM2 信封时间窗口（毫秒，默认 5 分钟） */
        private long envelopeTtlMs = 5 * 60 * 1000L;
    }
}
