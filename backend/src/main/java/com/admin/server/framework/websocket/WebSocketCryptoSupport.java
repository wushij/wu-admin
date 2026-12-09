package com.admin.server.framework.websocket;

import com.admin.server.framework.security.core.util.Sm4GcmUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * WebSocket 消息 SM4-GCM 信封加解密。
 *
 * <p><b>密钥来源：</b>握手阶段按 {@code clientId} 从 Redis 读取会话 SM4 密钥
 * （{@code security:session-sm4:{clientId}}），存入 session attributes；
 * 连接生命周期内始终使用同一把密钥，避免与 HTTP 会话密钥续期/轮换产生
 * "服务端已换钥、客户端还在用旧钥"的错配。</p>
 *
 * <p><b>信封格式：</b>{@code {"enc":"SM4-GCM","data":"<Base64(IV+CT+Tag)>"}}，
 * 与 HTTP 链路的 SM4-GCM 报文逐字节同格式。</p>
 *
 * <p><b>兼容策略：</b>客户端未携带 clientId、Redis 中无会话密钥（旧版本或未协商）时
 * 保持明文收发；加密异常时丢弃该帧而不是降级明文——有密钥却加密失败说明链路异常，
 * 此时把本应加密的内容明文发出去等于防线失效，丢一帧比泄露消息安全。
 * 解密失败同样丢弃消息，不回退明文解析，避免绕过认证。</p>
 */
@Slf4j
@Component
public class WebSocketCryptoSupport {

    /** session attributes 中缓存会话 SM4 密钥的键 */
    public static final String ATTR_SM4_KEY = "wsSm4Key";
    /** 信封协议标识 */
    public static final String ENVELOPE_ENC = "SM4-GCM";
    /** 信封字段：协议标识 */
    public static final String FIELD_ENC = "enc";
    /** 信封字段：密文 */
    public static final String FIELD_DATA = "data";

    private final ObjectMapper objectMapper;
    private final boolean encryptEnabled;

    public WebSocketCryptoSupport(ObjectMapper objectMapper,
                                  @Value("${app.websocket.encrypt-enabled:true}") boolean encryptEnabled) {
        this.objectMapper = objectMapper;
        this.encryptEnabled = encryptEnabled;
    }

    /**
     * 加密出站消息。
     *
     * @return 加密信封；未启用加密或无会话密钥时返回原文（旧客户端兼容）；
     *         加密失败返回 {@code null}，调用方必须丢弃该消息，不得改为明文发送
     */
    public String encrypt(Map<String, Object> attributes, String plainJson) {
        if (!encryptEnabled || plainJson == null || plainJson.isEmpty()) {
            return plainJson;
        }
        String key = resolveKey(attributes);
        if (key == null) {
            return plainJson;
        }
        try {
            Map<String, String> envelope = new LinkedHashMap<>();
            envelope.put(FIELD_ENC, ENVELOPE_ENC);
            envelope.put(FIELD_DATA, Sm4GcmUtil.encryptToBase64(key, plainJson));
            return objectMapper.writeValueAsString(envelope);
        } catch (Exception e) {
            log.error("WebSocket 消息加密失败，已丢弃该消息 userId={}: {}", userId(attributes), e.getMessage());
            return null;
        }
    }

    /**
     * 解密入站消息。
     *
     * <p><b>强制防降级：</b>若当前连接已绑定会话 SM4 密钥且加密开启，严禁接收任何未加密明文帧
     * （非 JSON 或未携带 {@code enc: "SM4-GCM"} 的消息直接丢弃返回 {@code null}）；
     * 仅在未绑定会话密钥（全局加密关闭）时原样放行明文。</p>
     *
     * @return 解密后的明文；被拒绝或解密失败返回 {@code null}（调用方应丢弃）
     */
    public String decrypt(Map<String, Object> attributes, String payload) {
        if (!encryptEnabled || payload == null) {
            return payload;
        }
        String key = resolveKey(attributes);
        String trimmed = payload.trim();
        if (!trimmed.startsWith("{")) {
            if (key != null) {
                log.warn("WebSocket 加密连接收到非信封明文帧，已按防降级策略丢弃 userId={}", userId(attributes));
                return null;
            }
            return payload;
        }
        JsonNode node;
        try {
            node = objectMapper.readTree(trimmed);
        } catch (Exception e) {
            if (key != null) {
                log.warn("WebSocket 加密连接收到非法格式明文帧，已丢弃 userId={}", userId(attributes));
                return null;
            }
            return payload;
        }
        if (!ENVELOPE_ENC.equals(node.path(FIELD_ENC).asText(""))) {
            if (key != null) {
                log.warn("WebSocket 加密连接收到未加密明文 JSON 帧，已按防降级策略丢弃 userId={}", userId(attributes));
                return null;
            }
            return payload;
        }
        if (key == null) {
            log.warn("WebSocket 收到加密消息但连接无会话密钥，已丢弃 userId={}", userId(attributes));
            return null;
        }
        try {
            return Sm4GcmUtil.decryptFromBase64(key, node.path(FIELD_DATA).asText(""));
        } catch (Exception e) {
            log.warn("WebSocket 消息解密失败，已丢弃 userId={}: {}", userId(attributes), e.getMessage());
            return null;
        }
    }

    private String resolveKey(Map<String, Object> attributes) {
        if (attributes == null) {
            return null;
        }
        Object key = attributes.get(ATTR_SM4_KEY);
        if (key instanceof String text && !text.isBlank()) {
            return text;
        }
        return null;
    }

    private Long userId(Map<String, Object> attributes) {
        if (attributes == null) {
            return null;
        }
        Object value = attributes.get("userId");
        if (value instanceof Long l) {
            return l;
        }
        if (value != null) {
            try {
                return Long.parseLong(value.toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }
}
