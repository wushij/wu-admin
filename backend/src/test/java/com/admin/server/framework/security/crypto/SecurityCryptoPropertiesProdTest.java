package com.admin.server.framework.security.crypto;

import com.admin.server.framework.security.config.SecurityCryptoProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 生产环境密钥配置启动校验测试。
 *
 * <p>这是部署前的最后一道闸门：线上 prod profile 下任一密钥缺失或格式错误都会
 * 直接拒绝启动。本测试用真实生成的生产密钥模拟整条校验链，确保镜像里的配置
 * 与代码校验逻辑完全匹配，避免上线才发现起不来。</p>
 */
@DisplayName("生产密钥配置启动校验")
class SecurityCryptoPropertiesProdTest {

    /** 生产环境实际使用的密钥（与上传到服务器的 backend.env 一致） */
    private static final String DB_KEY = "o6weoyaioQi/fnmQ";
    private static final String SEARCH_KEY = "b0a5b2f0139d40f407b53a41e6348e130d4d08332d828f50dd30d58679eaf02f";
    private static final String SM2_PRIV = "3b683f1cc60132d2476a08dc2679372890a91c7642b302d2436d33937a2522ec";
    private static final String SM2_PUB = "04209d51d1613cbeb935c8f9312d46be9cabfd62a3190922595adda87cb32957adf31b7ef8f0f1062efe506bf99d00f45d171d45fbaa8b35711267f8d533291a4d";

    /** 构造 prod profile 的配置对象 */
    private SecurityCryptoProperties prodProperties() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("prod");
        SecurityCryptoProperties props = new SecurityCryptoProperties(env);
        props.setDbStorageKey(DB_KEY);
        props.setSearchIndexKey(SEARCH_KEY);
        // 首次部署保持关闭：先起服务，再执行迁移，最后开启回填
        props.setDbEncryptEnabled(false);
        SecurityCryptoProperties.Sm2Properties sm2 = new SecurityCryptoProperties.Sm2Properties();
        sm2.setKeyVersion(1);
        sm2.setPrivateKey(SM2_PRIV);
        sm2.setPublicKey(SM2_PUB);
        props.setSm2(sm2);
        return props;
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
    @DisplayName("prod 下 SM2 公私钥不匹配必须拒绝启动")
    void prodMismatchedSm2PairFails() {
        SecurityCryptoProperties props = prodProperties();
        // 换一个不配对的公钥（dev 环境那对）
        props.getSm2().setPublicKey(
                "04734d163c183106a53c69c79b7dcc4f37e109f20d5657f4d187cd0630261ff08c48338ecb11fa455228e87d1d868ad9dd0dafbb81a17147747c8d44b5ed2cdad3");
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
        assertEquals(16, key16.getBytes(java.nio.charset.StandardCharsets.UTF_8).length,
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
}
