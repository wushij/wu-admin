package com.admin.server.platform.config.infrastructure.crypto;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.admin.server.framework.security.config.SecurityCryptoProperties;
import com.admin.server.framework.security.core.util.SecureRandomUtil;
import com.admin.server.platform.config.application.SystemConfigHelper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("系统配置敏感字段 SM4-GCM 加解密")
class SysConfigSecretCryptoTest {

    private SecurityCryptoProperties propsWithKeys(String configKey, String dbKey) {
        SecurityCryptoProperties props = new SecurityCryptoProperties(new MockEnvironment());
        props.setConfigStorageKey(configKey);
        props.setDbStorageKey(dbKey);
        return props;
    }

    @Test
    @DisplayName("支付私钥与云密钥写入前加密为 ENC:SM4:，读取后完整还原")
    void encryptAndDecryptPaymentSecrets() {
        SysConfigSecretCrypto crypto = new SysConfigSecretCrypto(
                propsWithKeys(SecureRandomUtil.randomHex(32), SecureRandomUtil.randomHex(32)));

        JSONObject plain = JSONUtil.parseObj("""
                {
                  "wechatPay": {
                    "mchId": "1900000109",
                    "apiV3Key": "v3-secret-key-2026",
                    "privateKey": "-----BEGIN PRIVATE KEY-----\\nMIIEvgIBADAN\\n-----END PRIVATE KEY-----"
                  },
                  "alipay": {
                    "appId": "2021000000000001",
                    "privateKey": "alipay-rsa2-private-key"
                  }
                }
                """);

        JSONObject encrypted = crypto.encryptGroupJson(SystemConfigHelper.GROUP_PAYMENT, plain);

        // 非敏感字段明文保留
        assertEquals("1900000109", encrypted.getByPath("wechatPay.mchId"));
        assertEquals("2021000000000001", encrypted.getByPath("alipay.appId"));

        // 敏感字段必须以 ENC:SM4: 密文形式存储且不含明文片段
        String encV3 = String.valueOf(encrypted.getByPath("wechatPay.apiV3Key"));
        String encWxPriv = String.valueOf(encrypted.getByPath("wechatPay.privateKey"));
        String encAliPriv = String.valueOf(encrypted.getByPath("alipay.privateKey"));
        assertTrue(SysConfigSecretCrypto.isEncryptedValue(encV3));
        assertTrue(SysConfigSecretCrypto.isEncryptedValue(encWxPriv));
        assertTrue(SysConfigSecretCrypto.isEncryptedValue(encAliPriv));
        assertFalse(encV3.contains("v3-secret-key-2026"));

        // 解密还原后与原文一致
        JSONObject decrypted = crypto.decryptGroupJson(SystemConfigHelper.GROUP_PAYMENT, encrypted);
        assertEquals("v3-secret-key-2026", decrypted.getByPath("wechatPay.apiV3Key"));
        assertEquals(plain.getByPath("wechatPay.privateKey"), decrypted.getByPath("wechatPay.privateKey"));
        assertEquals("alipay-rsa2-private-key", decrypted.getByPath("alipay.privateKey"));
    }

    @Test
    @DisplayName("第三方配置自定义搜索引擎 apiKey 支持加解密且防跨字段密文平移")
    void encryptsCustomWebSearchApiKeysAndBindsAad() {
        SysConfigSecretCrypto crypto = new SysConfigSecretCrypto(
                propsWithKeys(null, SecureRandomUtil.randomHex(32)));

        JSONObject plain = JSONUtil.parseObj("""
                {
                  "tavily": {"apiKey": "tvly-secret-1"},
                  "webSearch": {
                    "customProviders": [
                      {"id": "p1", "apiKey": "custom-secret-p1"},
                      {"id": "p2", "apiKey": "custom-secret-p2"}
                    ]
                  }
                }
                """);

        JSONObject encrypted = crypto.encryptGroupJson(SystemConfigHelper.GROUP_THIRD_PARTY, plain);
        String encTavily = encrypted.getJSONObject("tavily").getStr("apiKey");
        String encP1 = encrypted.getJSONObject("webSearch").getJSONArray("customProviders")
                .getJSONObject(0).getStr("apiKey");
        assertTrue(SysConfigSecretCrypto.isEncryptedValue(encTavily));
        assertTrue(SysConfigSecretCrypto.isEncryptedValue(encP1));

        // 攻击模拟：把 p1 的密文平移替换到 tavily.apiKey（AAD 不同必须认证失败并 Fail-Closed 置空）
        JSONObject tampered = JSONUtil.parseObj(encrypted.toString());
        tampered.getJSONObject("tavily").set("apiKey", encP1);
        JSONObject decryptedTampered = crypto.decryptGroupJson(SystemConfigHelper.GROUP_THIRD_PARTY, tampered);
        assertEquals("", decryptedTampered.getJSONObject("tavily").getStr("apiKey"));
        assertEquals("custom-secret-p2", decryptedTampered.getJSONObject("webSearch")
                .getJSONArray("customProviders").getJSONObject(1).getStr("apiKey"));
    }

    @Test
    @DisplayName("存量无前缀明文自动兼容透传，密钥轮换可通过历史密钥平滑解密")
    void supportsLegacyPlaintextAndKeyRotation() {
        String oldKey = SecureRandomUtil.randomHex(32);
        String newKey = SecureRandomUtil.randomHex(32);

        SysConfigSecretCrypto oldCrypto = new SysConfigSecretCrypto(propsWithKeys(oldKey, null));
        JSONObject plain = JSONUtil.parseObj("{\"password\":\"smtp-pass-123\"}");
        JSONObject encryptedWithOld = oldCrypto.encryptGroupJson(SystemConfigHelper.GROUP_EMAIL, plain);

        // 存量明文直接透传
        JSONObject legacyPlain = JSONUtil.parseObj("{\"password\":\"legacy-plain-pass\"}");
        assertEquals("legacy-plain-pass",
                oldCrypto.decryptGroupJson(SystemConfigHelper.GROUP_EMAIL, legacyPlain).getStr("password"));

        // 密钥轮换后保留历史密钥，仍能解开旧密文
        SecurityCryptoProperties rotatedProps = propsWithKeys(newKey, null);
        rotatedProps.setConfigStoragePreviousKeys(List.of(oldKey));
        SysConfigSecretCrypto rotatedCrypto = new SysConfigSecretCrypto(rotatedProps);
        assertEquals("smtp-pass-123",
                rotatedCrypto.decryptGroupJson(SystemConfigHelper.GROUP_EMAIL, encryptedWithOld).getStr("password"));
    }
}
