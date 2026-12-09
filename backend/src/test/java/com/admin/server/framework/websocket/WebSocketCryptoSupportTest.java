package com.admin.server.framework.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("WebSocket 消息加解密")
class WebSocketCryptoSupportTest {

    private static final String VALID_KEY = "0123456789abcdef0123456789abcdef";
    private static final String WRONG_KEY = "ffffffffffffffffffffffffffffffff";
    private static final String PLAIN = "{\"type\":\"ping\"}";

    private final WebSocketCryptoSupport support =
            new WebSocketCryptoSupport(new ObjectMapper(), true);

    private Map<String, Object> attrsWithKey(String key) {
        Map<String, Object> attributes = new HashMap<>();
        attributes.put("userId", 1L);
        if (key != null) {
            attributes.put(WebSocketCryptoSupport.ATTR_SM4_KEY, key);
        }
        return attributes;
    }

    @Test
    @DisplayName("有会话密钥：加密为信封并可还原明文")
    void encryptAndDecrypt_roundTrip() {
        Map<String, Object> attributes = attrsWithKey(VALID_KEY);

        String cipher = support.encrypt(attributes, PLAIN);

        assertTrue(cipher.contains("\"enc\":\"SM4-GCM\""));
        assertFalse(cipher.contains("ping"));
        assertEquals(PLAIN, support.decrypt(attributes, cipher));
    }

    @Test
    @DisplayName("无会话密钥：保持明文收发，兼容旧客户端")
    void noSessionKey_keepsPlainText() {
        Map<String, Object> attributes = attrsWithKey(null);

        assertEquals(PLAIN, support.encrypt(attributes, PLAIN));
        assertEquals(PLAIN, support.decrypt(attributes, PLAIN));
    }

    @Test
    @DisplayName("密钥不匹配：解密返回 null，调用方丢弃消息")
    void wrongKey_returnsNull() {
        String cipher = support.encrypt(attrsWithKey(VALID_KEY), PLAIN);

        assertNull(support.decrypt(attrsWithKey(WRONG_KEY), cipher));
    }

    @Test
    @DisplayName("加密消息但连接无密钥：返回 null，不按明文解析")
    void encryptedWithoutKey_returnsNull() {
        String cipher = support.encrypt(attrsWithKey(VALID_KEY), PLAIN);

        assertNull(support.decrypt(attrsWithKey(null), cipher));
    }

    @Test
    @DisplayName("加密失败：返回 null 由调用方丢弃，绝不降级明文")
    void encryptFailure_returnsNullInsteadOfPlainText() {
        // 有会话密钥但密钥本身不合法（长度不对），加密必然失败
        Map<String, Object> attributes = attrsWithKey("not-a-valid-key");

        assertNull(support.encrypt(attributes, PLAIN),
                "有密钥却加密失败说明链路异常，必须丢弃消息而不是明文发送");
    }

    @Test
    @DisplayName("已绑定会话密钥的连接拒绝明文入站帧（防降级）")
    void encryptedConnectionRejectsPlaintextInboundFrames() {
        Map<String, Object> attrs = attrsWithKey(VALID_KEY);
        assertNull(support.decrypt(attrs, PLAIN), "加密连接收到明文 JSON 必须丢弃");
        assertNull(support.decrypt(attrs, "raw-ping"), "加密连接收到非 JSON 明文必须丢弃");
    }

    @Test
    @DisplayName("开关关闭：始终明文")
    void disabled_keepsPlainText() {
        WebSocketCryptoSupport disabled =
                new WebSocketCryptoSupport(new ObjectMapper(), false);

        assertEquals(PLAIN, disabled.encrypt(attrsWithKey(VALID_KEY), PLAIN));
        assertEquals(PLAIN, disabled.decrypt(attrsWithKey(VALID_KEY), PLAIN));
    }
}
