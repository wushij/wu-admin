package com.admin.server.framework.security.crypto;

import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.util.SecureRandomUtil;
import com.admin.server.framework.security.core.util.Sm2Util;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 生产环境密钥配置启动校验测试。
 *
 * <p>这是部署前的最后一道闸门：线上 prod profile 下任一密钥缺失或格式错误都会
 * 直接拒绝启动。本测试模拟整条校验链，确保配置与代码校验逻辑完全匹配，
 * 避免上线才发现起不来。</p>
 *
 * <p><b>密钥一律在测试内随机生成。</b>此前这里直接写入了线上使用的真实密钥，
 * 等于把生产根密钥连同 git 历史一起公开。测试只需要「格式合法的密钥」，
 * 不需要也不允许使用任何真实密钥。</p>
 */
@DisplayName("生产密钥配置启动校验")
class SecurityCryptoPropertiesProdTest {

    /** 16 字节数据库字段加密密钥（随机生成：16 个十六进制字符即 16 字节） */
    private static final String DB_KEY = SecureRandomUtil.randomHex(16);
    /** 盲索引密钥（随机生成） */
    private static final String SEARCH_KEY = SecureRandomUtil.randomHex(32);
    /** 16 字节文件落盘加密密钥（随机生成，与数据库密钥互不复用） */
    private static final String FILE_KEY = SecureRandomUtil.randomHex(16);
    /** SM2 密钥对（随机生成） */
    private static final Sm2Util.Sm2KeyPair SM2_PAIR = Sm2Util.generateKeyPair();

    /** 构造 prod profile 的配置对象 */
    private SecurityCryptoProperties prodProperties() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        SecurityCryptoProperties props = new SecurityCryptoProperties(env);
        props.setDbStorageKey(DB_KEY);
        props.setSearchIndexKey(SEARCH_KEY);
        props.setFileStorageKey(FILE_KEY);
        // 首次部署保持关闭：先起服务，再执行迁移，最后开启回填
        props.setDbEncryptEnabled(false);
        props.setSm2(prodSm2());
        return props;
    }

    private SecurityCryptoProperties.Sm2Properties prodSm2() {
        SecurityCryptoProperties.Sm2Properties sm2 = new SecurityCryptoProperties.Sm2Properties();
        sm2.setKeyVersion(1);
        sm2.setPrivateKey(SM2_PAIR.privateKeyHex());
        sm2.setPublicKey(SM2_PAIR.publicKeyHex());
        return sm2;
    }

    @Test
    @DisplayName("prod 下完整密钥配置必须校验通过")
    void prodWithFullKeysPasses() {
        SecurityCryptoProperties props = prodProperties();
        assertDoesNotThrow((org.junit.jupiter.api.function.Executable) props::validateOnStartup,
                "生产密钥齐全时不应抛异常，否则线上无法启动");
    }

    @Test
    @DisplayName("prod 下缺盲索引密钥必须拒绝启动")
    void prodMissingSearchKeyFails() {
        SecurityCryptoProperties props = prodProperties();
        props.setSearchIndexKey(null);
        IllegalStateException ex = assertThrows(IllegalStateException.class, (org.junit.jupiter.api.function.Executable) props::validateOnStartup);
        assertTrue(ex.getMessage().contains("search-index-key"), "错误信息应指出缺失的配置项");
    }

    @Test
    @DisplayName("prod 下缺 SM2 私钥必须拒绝启动")
    void prodMissingSm2PrivateKeyFails() {
        SecurityCryptoProperties props = prodProperties();
        props.getSm2().setPrivateKey(null);
        IllegalStateException ex = assertThrows(IllegalStateException.class, (org.junit.jupiter.api.function.Executable) props::validateOnStartup);
        assertTrue(ex.getMessage().contains("sm2.private-key"));
    }

    @Test
    @DisplayName("文件落盘加密默认开启，缺文件密钥必须拒绝启动")
    void fileEncryptEnabledByDefaultRequiresFileKey() {
        SecurityCryptoProperties props = prodProperties();
        assertTrue(props.isFileEncryptEnabled(), "文件落盘加密应默认开启，避免生产静默落明文");
        props.setFileStorageKey(null);
        IllegalStateException ex = assertThrows(IllegalStateException.class, (org.junit.jupiter.api.function.Executable) props::validateOnStartup);
        assertTrue(ex.getMessage().contains("file-storage-key"), "错误信息应指出缺失的配置项");
    }

    @Test
    @DisplayName("prod 下 SM2 公私钥不匹配必须拒绝启动")
    void prodMismatchedSm2PairFails() {
        SecurityCryptoProperties props = prodProperties();
        // 换另一对密钥的公钥，制造公私钥错配
        props.getSm2().setPublicKey(Sm2Util.generateKeyPair().publicKeyHex());
        IllegalStateException ex = assertThrows(IllegalStateException.class, (org.junit.jupiter.api.function.Executable) props::validateOnStartup);
        assertTrue(ex.getMessage().contains("不一致"), "必须拦住公私钥错配");
    }

    @Test
    @DisplayName("字段加密关闭时允许缺 db 密钥（首次部署路径）")
    void dbEncryptDisabledAllowsMissingDbKey() {
        SecurityCryptoProperties props = prodProperties();
        props.setDbStorageKey(null);
        props.setDbEncryptEnabled(false);
        assertDoesNotThrow((org.junit.jupiter.api.function.Executable) props::validateOnStartup,
                "首次部署 db-encrypt-enabled=false 时不应强制要求数据库密钥");
    }

    @Test
    @DisplayName("字段加密开启时缺 db 密钥必须拒绝启动")
    void dbEncryptEnabledRequiresDbKey() {
        SecurityCryptoProperties props = prodProperties();
        props.setDbStorageKey(null);
        props.setDbEncryptEnabled(true);
        assertThrows(IllegalStateException.class, (org.junit.jupiter.api.function.Executable) props::validateOnStartup,
                "开启字段加密后必须有数据库密钥，否则会退化成明文存储");
    }

    @Test
    @DisplayName("密钥正确归一化为 16 字节")
    void dbKeyNormalizesTo16Bytes() {
        SecurityCryptoProperties props = prodProperties();
        String key16 = props.resolveDbStorageKey16();
        assertEquals(16, key16.getBytes(StandardCharsets.UTF_8).length,
                "16 字节密钥应原样保留，不能被截断或补零");
    }

    @Test
    @DisplayName("SM2 公钥格式合法且为未压缩 130 位")
    void sm2PublicKeyNormalized() {
        SecurityCryptoProperties props = prodProperties();
        props.validateOnStartup();
        String pub = props.getActiveSm2PublicKey();
        assertNotNull(pub);
        assertEquals(130, pub.length(), "应归一化为 130 位未压缩 hex");
        assertTrue(pub.startsWith("04"));
    }

    @Test
    @DisplayName("AI 模型密钥未配置时返回空，且不影响启动")
    void aiModelKeyIsOptional() {
        SecurityCryptoProperties props = prodProperties();
        props.setAiModelKey(null);
        assertDoesNotThrow((org.junit.jupiter.api.function.Executable) props::validateOnStartup,
                "未使用 AI 助手的部署不应被强制要求配置该密钥");
        assertNull(props.resolveAiModelKey16(), "未配置必须返回空，由调用方决定是否拒绝保存");
        props.setAiModelKey("   ");
        assertNull(props.resolveAiModelKey16(), "全空白等同于未配置");
    }

    @Test
    @DisplayName("AI 模型密钥归一化为 16 字节，长度不足时拒绝")
    void aiModelKeyNormalizesTo16Bytes() {
        SecurityCryptoProperties props = prodProperties();

        // 32 个十六进制字符即 32 字节，超过 16 字节：应被压缩到 16 字节
        props.setAiModelKey(SecureRandomUtil.randomHex(32));
        String longKey = props.resolveAiModelKey16();
        assertEquals(16, longKey.getBytes(StandardCharsets.ISO_8859_1).length, "超过 16 字节的密钥应被压缩到 16 字节");

        // 16 个十六进制字符恰好 16 字节：应原样保留
        props.setAiModelKey(SecureRandomUtil.randomHex(16));
        String exactKey = props.resolveAiModelKey16();
        assertEquals(16, exactKey.getBytes(StandardCharsets.UTF_8).length, "恰好 16 字节的密钥应原样保留");

        props.setAiModelKey("too-short");
        assertThrows(IllegalStateException.class, props::resolveAiModelKey16, "不足 16 字节的弱密钥必须被拒绝");
    }

    @Test
    @DisplayName("签名专用私钥：格式非法或版本号非法时拒绝启动")
    void dedicatedSigningKeyValidated() {
        SecurityCryptoProperties props = prodProperties();
        props.getSm2().setSignPrivateKey("not-a-hex-key");
        assertThrows(IllegalStateException.class, (org.junit.jupiter.api.function.Executable) props::validateOnStartup,
                "签名专用私钥格式非法必须在启动期拦住，而不是等到封锚时才失败");

        SecurityCryptoProperties valid = prodProperties();
        valid.getSm2().setSignPrivateKey(Sm2Util.generateKeyPair().privateKeyHex());
        valid.getSm2().setSignKeyVersion(0);
        assertThrows(IllegalStateException.class, (org.junit.jupiter.api.function.Executable) valid::validateOnStartup,
                "签名密钥版本号必须是正整数");
    }

    @Test
    @DisplayName("文件加密密钥安静读取：未配置或非法返回空，合法时与强制读取结果一致")
    void fileStorageKeyQuietlyResolvesConsistently() {
        SecurityCryptoProperties props = prodProperties();

        props.setFileStorageKey(null);
        assertNull(props.resolveFileStorageKey16Quietly(), "未配置时应安静返回空，由装饰器决定能否读加密文件");

        props.setFileStorageKey("short");
        assertNull(props.resolveFileStorageKey16Quietly(),
                "关闭加密时非法密钥不得抛异常，否则明文文件也会一起不可用");

        // 超过 16 字节的密钥必须与强制读取给出同一结果：
        // 落盘密钥的派生口径一旦改变，存量加密文件就无法解密
        props.setFileStorageKey(SecureRandomUtil.randomHex(48));
        assertEquals(props.resolveFileStorageKey16(), props.resolveFileStorageKey16Quietly());
    }

    @Test
    @DisplayName("签名密钥：配置专用私钥时用它，未配置时沿用解密私钥")
    void resolveSigningKeyPrefersDedicatedKey() {
        SecurityCryptoProperties fallback = prodProperties();
        fallback.validateOnStartup();
        SecurityCryptoProperties.Sm2SigningKey fallbackKey = fallback.resolveSm2SigningKey();
        assertFalse(fallbackKey.dedicated());
        assertEquals(1, fallbackKey.keyVersion());
        assertEquals(SM2_PAIR.privateKeyHex(), fallbackKey.privateKeyHex());

        SecurityCryptoProperties dedicated = prodProperties();
        Sm2Util.Sm2KeyPair signingPair = Sm2Util.generateKeyPair();
        dedicated.getSm2().setSignPrivateKey(signingPair.privateKeyHex());
        dedicated.getSm2().setSignKeyVersion(2);
        SecurityCryptoProperties.Sm2SigningKey dedicatedKey = dedicated.resolveSm2SigningKey();
        assertTrue(dedicatedKey.dedicated());
        assertEquals(2, dedicatedKey.keyVersion());
        assertEquals(signingPair.privateKeyHex(), dedicatedKey.privateKeyHex(), "链锚签名不得再使用解密私钥");
    }

    @Test
    @DisplayName("prod 下禁止使用 application-dev.yml 内置演示密钥")
    void prodRejectsDevDemoKeys() {
        SecurityCryptoProperties props = prodProperties();
        props.setDbEncryptEnabled(true);
        props.setDbStorageKey("dev-db-key-16byte");
        IllegalStateException ex = assertThrows(IllegalStateException.class, props::validateOnStartup);
        assertTrue(ex.getMessage().contains("开发演示密钥"));
    }

    @Test
    @DisplayName("prod 下禁止核心密钥互相复用，也禁止签密 SM2 私钥相同")
    void prodRejectsKeyReuse() {
        SecurityCryptoProperties reusedSym = prodProperties();
        reusedSym.setFileStorageKey(DB_KEY);
        IllegalStateException symEx = assertThrows(IllegalStateException.class, reusedSym::validateOnStartup);
        assertTrue(symEx.getMessage().contains("密钥复用"));

        SecurityCryptoProperties reusedSm2 = prodProperties();
        reusedSm2.getSm2().setSignPrivateKey(SM2_PAIR.privateKeyHex().toUpperCase());
        IllegalStateException sm2Ex = assertThrows(IllegalStateException.class, reusedSm2::validateOnStartup);
        assertTrue(sm2Ex.getMessage().contains("密钥复用"));
    }

    @Test
    @DisplayName("独立 master-kek 与 config-storage-key 校验及领域分离派生")
    void masterKekAndConfigStorageKeySupport() {
        SecurityCryptoProperties props = prodProperties();
        String kek = SecureRandomUtil.randomHex(32);
        String cfgKey = SecureRandomUtil.randomHex(32);
        props.setMasterKek(kek);
        props.setConfigStorageKey(cfgKey);
        assertDoesNotThrow(props::validateOnStartup);

        assertEquals(2, props.resolveMasterKekCandidates16().size());
        assertNotEquals(props.resolveDbStorageKey16(), props.resolveMasterKek16());
        assertNotEquals(props.resolveDbStorageKey16(), props.resolveConfigStorageKey16Quietly());

        // 未配置独立 config-storage-key 时，派生的子密钥仍与原 db/kek 不同（领域分离）
        props.setConfigStorageKey(null);
        String derived = props.resolveConfigStorageKey16Quietly();
        assertNotNull(derived);
        assertNotEquals(props.resolveMasterKek16(), derived);
        assertNotEquals(props.resolveDbStorageKey16(), derived);
    }
}
