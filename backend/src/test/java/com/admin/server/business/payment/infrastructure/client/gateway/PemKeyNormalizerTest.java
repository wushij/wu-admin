package com.admin.server.business.payment.infrastructure.client.gateway;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("PemKeyNormalizer 密钥格式兼容测试")
class PemKeyNormalizerTest {

    @Test
    @DisplayName("裸 Base64 自动包裹 PEM 头尾")
    void ensurePem_wrapsRawBase64() {
        String pem = PemKeyNormalizer.ensurePem("MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQC", "PRIVATE KEY");
        assertTrue(pem.startsWith("-----BEGIN PRIVATE KEY-----\n"));
        assertTrue(pem.endsWith("-----END PRIVATE KEY-----\n"));
    }

    @Test
    @DisplayName("已有 PEM 头尾时保持并归一化换行")
    void ensurePem_preservesExistingHeaders() {
        String raw = "-----BEGIN PUBLIC KEY-----\\nABC\\n-----END PUBLIC KEY-----";
        String pem = PemKeyNormalizer.ensurePem(raw, "PUBLIC KEY");
        assertEquals("-----BEGIN PUBLIC KEY-----\nABC\n-----END PUBLIC KEY-----", pem);
    }

    @Test
    @DisplayName("支付宝公钥/私钥剥离 PEM 头尾与换行")
    void stripPemHeaders_returnsSingleLineBase64() {
        String raw = "-----BEGIN PRIVATE KEY-----\r\nABCD1234\r\nEFGH5678\r\n-----END PRIVATE KEY-----";
        assertEquals("ABCD1234EFGH5678", PemKeyNormalizer.stripPemHeaders(raw));
    }
}
