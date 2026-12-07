package com.admin.server.framework.websocket;

import com.admin.server.framework.security.core.AuthTokenResolver;
import com.admin.server.framework.security.core.service.TokenService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.lang.NonNull;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.util.Map;

/**
 * WebSocket 握手鉴权：Header / Cookie 优先，移动端 H5 等无法自定义 WS Header 时回退 URL 查询参数。
 *
 * <p>鉴权通过后，若握手携带合法 {@code clientId}，则从 Redis 读取该客户端的会话 SM4 密钥
 * 并缓存到连接属性，供后续消息加解密使用。读取失败或密钥不存在时连接仍可建立，
 * 消息按明文收发（兼容旧客户端）。</p>
 */
@Slf4j
@Component
public class WebSocketHandshakeInterceptor implements HandshakeInterceptor {

    /** 与 HTTP 链路保持一致的会话 SM4 密钥前缀 */
    private static final String SESSION_SM4_KEY_PREFIX = "security:session-sm4:";
    private static final int CLIENT_ID_MIN_LEN = 8;
    private static final int CLIENT_ID_MAX_LEN = 128;

    private final TokenService tokenService;
    private final StringRedisTemplate stringRedisTemplate;
    private final boolean encryptEnabled;

    public WebSocketHandshakeInterceptor(TokenService tokenService,
                                         StringRedisTemplate stringRedisTemplate,
                                         @Value("${app.websocket.encrypt-enabled:true}") boolean encryptEnabled) {
        this.tokenService = tokenService;
        this.stringRedisTemplate = stringRedisTemplate;
        this.encryptEnabled = encryptEnabled;
    }

    @Override
    public boolean beforeHandshake(@NonNull ServerHttpRequest request, @NonNull ServerHttpResponse response,
                                   @NonNull WebSocketHandler wsHandler, @NonNull Map<String, Object> attributes) {
        if (!(request instanceof ServletServerHttpRequest servletRequest)) {
            return false;
        }
        String token = AuthTokenResolver.resolve(servletRequest.getServletRequest(), true);
        if (!StringUtils.hasText(token)) {
            return false;
        }
        Long userId = tokenService.getUserId(token);
        if (userId == null) {
            return false;
        }
        attributes.put("userId", userId);
        return attachSessionSm4Key(servletRequest.getServletRequest(), attributes);
    }

    /**
     * 解析 clientId 并绑定会话 SM4 密钥。
     *
     * <p>加密开启时，携带合法 clientId 但 Redis 中无密钥的连接直接拒绝，
     * 让客户端在 session-sign-init 完成后重连，保证连接首帧即加密；
     * 未携带 clientId 的旧客户端与全局关闭加密时仍允许明文连接。</p>
     *
     * @return {@code false} 表示拒绝握手
     */
    private boolean attachSessionSm4Key(HttpServletRequest request, Map<String, Object> attributes) {
        String clientId = request.getParameter("clientId");
        if (!StringUtils.hasText(clientId)) {
            clientId = request.getHeader("X-Client-Id");
        }
        if (!isValidClientId(clientId)) {
            return true;
        }
        attributes.put("clientId", clientId.trim());
        if (!encryptEnabled) {
            return true;
        }
        try {
            String key = stringRedisTemplate.opsForValue().get(SESSION_SM4_KEY_PREFIX + clientId.trim());
            if (StringUtils.hasText(key)) {
                attributes.put(WebSocketCryptoSupport.ATTR_SM4_KEY, key);
                return true;
            }
            log.warn("WebSocket 握手缺少会话密钥，拒绝连接 clientId={}", clientId);
            return false;
        } catch (Exception e) {
            log.warn("读取 WebSocket 会话密钥失败，拒绝连接 clientId={}: {}", clientId, e.getMessage());
            return false;
        }
    }

    private boolean isValidClientId(String clientId) {
        return StringUtils.hasText(clientId)
                && clientId.length() >= CLIENT_ID_MIN_LEN
                && clientId.length() <= CLIENT_ID_MAX_LEN
                && clientId.matches("[A-Za-z0-9_-]+");
    }

    @Override
    public void afterHandshake(@NonNull ServerHttpRequest request, @NonNull ServerHttpResponse response,
                               @NonNull WebSocketHandler wsHandler, @Nullable Exception exception) {
    }
}
