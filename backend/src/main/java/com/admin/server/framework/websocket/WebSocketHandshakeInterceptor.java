package com.admin.server.framework.websocket;

import com.admin.server.common.util.ClientIpUtils;
import com.admin.server.framework.config.DynamicConfigProvider;
import com.admin.server.framework.security.core.AuthTokenResolver;
import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.RiskScoringApi;
import com.admin.server.framework.security.core.service.SessionKeyManager;
import com.admin.server.framework.security.core.service.TokenService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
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
 * WebSocket 握手鉴权与强制会话密钥绑定。
 *
 * <p><b>鉴权优先级：</b>
 * <ol>
 *   <li>优先校验并原子消费 URL 中的 30 秒一次性短效票据（{@code ?ticket=...}）；</li>
 *   <li>无票据时仅允许从请求头或 {@code HttpOnly Cookie} 读取令牌，彻底禁止通过 URL 查询参数传递长期 Token。</li>
 * </ol></p>
 *
 * <p><b>强制加密防降级：</b>当 {@code app.websocket.encrypt-enabled=true} 且系统运行态启用了 SM4 加密时，
 * 握手必须提供合法 {@code clientId}、通过归属校验且在 Redis 中成功绑定会话 SM4 密钥，
 * 不再因缺失或伪造 {@code clientId} 放行明文连接。</p>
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
    private final SessionKeyManager sessionKeyManager;
    private final WsTicketService wsTicketService;
    private final DynamicConfigProvider dynamicConfigProvider;
    private final RiskScoringApi riskScoringApi;
    private final boolean encryptEnabled;

    @Autowired
    public WebSocketHandshakeInterceptor(TokenService tokenService,
                                         StringRedisTemplate stringRedisTemplate,
                                         SessionKeyManager sessionKeyManager,
                                         WsTicketService wsTicketService,
                                         DynamicConfigProvider dynamicConfigProvider,
                                         RiskScoringApi riskScoringApi,
                                         @Value("${app.websocket.encrypt-enabled:true}") boolean encryptEnabled) {
        this.tokenService = tokenService;
        this.stringRedisTemplate = stringRedisTemplate;
        this.sessionKeyManager = sessionKeyManager;
        this.wsTicketService = wsTicketService;
        this.dynamicConfigProvider = dynamicConfigProvider;
        this.riskScoringApi = riskScoringApi;
        this.encryptEnabled = encryptEnabled;
    }

    /** 兼容既有 6 参单测构造器 */
    public WebSocketHandshakeInterceptor(TokenService tokenService,
                                         StringRedisTemplate stringRedisTemplate,
                                         SessionKeyManager sessionKeyManager,
                                         WsTicketService wsTicketService,
                                         DynamicConfigProvider dynamicConfigProvider,
                                         boolean encryptEnabled) {
        this(tokenService, stringRedisTemplate, sessionKeyManager, wsTicketService,
                dynamicConfigProvider, null, encryptEnabled);
    }

    @Override
    public boolean beforeHandshake(@NonNull ServerHttpRequest request, @NonNull ServerHttpResponse response,
                                   @NonNull WebSocketHandler wsHandler, @NonNull Map<String, Object> attributes) {
        if (!(request instanceof ServletServerHttpRequest servletRequest)) {
            return false;
        }
        HttpServletRequest httpRequest = servletRequest.getServletRequest();
        Long userId = resolveAuthenticatedUserId(httpRequest);
        if (userId == null) {
            return false;
        }
        // 账号级风控封禁校验：防止被封禁账号通过 WebSocket 绕过 HTTP 过滤器维持长连接
        if (isAccountRiskBlocked(httpRequest, userId)) {
            log.warn("WebSocket 握手被风控拒绝：账号处于封禁状态 userId={}", userId);
            return false;
        }
        attributes.put("userId", userId);
        return attachSessionSm4Key(httpRequest, attributes);
    }

    private boolean isAccountRiskBlocked(HttpServletRequest request, Long userId) {
        if (riskScoringApi == null || dynamicConfigProvider == null || !dynamicConfigProvider.isRiskEnabled()) {
            return false;
        }
        try {
            String clientIp = ClientIpUtils.resolve(request);
            return riskScoringApi.isBlocked(RiskPrincipal.ofUser(userId, clientIp));
        } catch (Exception e) {
            log.warn("WebSocket 握手读取账号风控状态失败，按放行处理: userId={}, error={}", userId, e.getMessage());
            return false;
        }
    }

    /**
     * 解析握手身份：优先一次性短效 ticket，其次仅允许 Header / HttpOnly Cookie，不再接受 URL 中的长期 Token。
     */
    private Long resolveAuthenticatedUserId(HttpServletRequest request) {
        String ticket = request.getParameter("ticket");
        if (StringUtils.hasText(ticket)) {
            Long uid = wsTicketService != null ? wsTicketService.consumeTicket(ticket) : null;
            if (uid == null) {
                log.warn("WebSocket 握手一次性票据无效或已过期，拒绝连接");
            }
            return uid;
        }
        String token = AuthTokenResolver.resolve(request, false);
        if (!StringUtils.hasText(token)) {
            return null;
        }
        return tokenService.getUserId(token);
    }

    /**
     * 解析 clientId 并绑定会话 SM4 密钥。
     *
     * <p>加密启用（{@code app.websocket.encrypt-enabled=true} 且运行态 SM4 加密生效）时，
     * 缺失 clientId、格式非法、归属不一致或 Redis 无密钥均直接拒绝握手，杜绝零成本明文降级。</p>
     */
    private boolean attachSessionSm4Key(HttpServletRequest request, Map<String, Object> attributes) {
        boolean requireEncryption = encryptEnabled
                && (dynamicConfigProvider == null || dynamicConfigProvider.isSm4EncryptEffective());

        String clientId = request.getParameter("clientId");
        if (!StringUtils.hasText(clientId)) {
            clientId = request.getHeader("X-Client-Id");
        }
        if (!isValidClientId(clientId)) {
            if (requireEncryption) {
                log.warn("WebSocket 握手缺少合法 clientId，加密已启用禁止明文降级连接");
                return false;
            }
            return true;
        }
        String cleanClientId = clientId.trim();
        attributes.put("clientId", cleanClientId);
        if (!requireEncryption) {
            return true;
        }
        try {
            Object userId = attributes.get("userId");
            if (userId instanceof Long uid && !sessionKeyManager.isOwnedBy(cleanClientId, uid)) {
                log.warn("WebSocket 握手 clientId 归属与当前账号不一致，拒绝连接 clientId={}, userId={}",
                        cleanClientId, uid);
                return false;
            }
            String key = stringRedisTemplate.opsForValue().get(SESSION_SM4_KEY_PREFIX + cleanClientId);
            if (StringUtils.hasText(key)) {
                attributes.put(WebSocketCryptoSupport.ATTR_SM4_KEY, key);
                return true;
            }
            log.warn("WebSocket 握手缺少会话密钥，拒绝连接 clientId={}", cleanClientId);
            return false;
        } catch (Exception e) {
            log.warn("读取 WebSocket 会话密钥失败，拒绝连接 clientId={}: {}", cleanClientId, e.getMessage());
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
