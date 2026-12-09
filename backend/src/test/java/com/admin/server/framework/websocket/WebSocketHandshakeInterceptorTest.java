package com.admin.server.framework.websocket;

import com.admin.server.framework.config.DynamicConfigProvider;
import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.RiskScoringApi;
import com.admin.server.framework.security.core.service.SessionKeyManager;
import com.admin.server.framework.security.core.service.TokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.socket.WebSocketHandler;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("WebSocket 握手鉴权与防降级强制加密")
class WebSocketHandshakeInterceptorTest {

    private static final String CLIENT_ID = "ws-client-12345678";
    private static final String SM4_KEY = "0123456789abcdef0123456789abcdef";
    private static final String VALID_TICKET = "a".repeat(64);

    private TokenService tokenService;
    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOps;
    private SessionKeyManager sessionKeyManager;
    private WsTicketService wsTicketService;
    private DynamicConfigProvider dynamicConfigProvider;
    private WebSocketHandshakeInterceptor interceptor;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        tokenService = mock(TokenService.class);
        redisTemplate = mock(StringRedisTemplate.class);
        valueOps = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        sessionKeyManager = mock(SessionKeyManager.class);
        wsTicketService = mock(WsTicketService.class);
        dynamicConfigProvider = mock(DynamicConfigProvider.class);
        when(dynamicConfigProvider.isSm4EncryptEffective()).thenReturn(true);

        interceptor = new WebSocketHandshakeInterceptor(
                tokenService, redisTemplate, sessionKeyManager, wsTicketService, dynamicConfigProvider, true);
    }

    @Test
    @DisplayName("禁止通过 URL 查询参数传递长期 Authorization Token 建立握手")
    void rejectsLongLivedTokenInQueryParam() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("Authorization", "long-lived-token");
        req.setParameter("clientId", CLIENT_ID);
        when(tokenService.getUserId("long-lived-token")).thenReturn(1L);

        Map<String, Object> attrs = new HashMap<>();
        boolean ok = interceptor.beforeHandshake(
                new ServletServerHttpRequest(req),
                new ServletServerHttpResponse(new MockHttpServletResponse()),
                mock(WebSocketHandler.class),
                attrs);

        assertFalse(ok, "URL 查询参数传长期 Token 必须被拒绝");
    }

    @Test
    @DisplayName("加密启用时缺失或非法 clientId 必须拒绝握手，禁止降级明文连接")
    void rejectsMissingOrInvalidClientIdWhenEncryptionRequired() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("ticket", VALID_TICKET);
        when(wsTicketService.consumeTicket(VALID_TICKET)).thenReturn(10L);

        Map<String, Object> attrs = new HashMap<>();
        boolean ok = interceptor.beforeHandshake(
                new ServletServerHttpRequest(req),
                new ServletServerHttpResponse(new MockHttpServletResponse()),
                mock(WebSocketHandler.class),
                attrs);

        assertFalse(ok, "加密开启但缺失 clientId 时不得放行明文连接");
    }

    @Test
    @DisplayName("合法一次性 ticket + 归属一致的 clientId 与会话密钥可正常建连并绑定加密属性")
    void acceptsValidTicketAndSessionKey() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("ticket", VALID_TICKET);
        req.setParameter("clientId", CLIENT_ID);
        when(wsTicketService.consumeTicket(VALID_TICKET)).thenReturn(10L);
        when(sessionKeyManager.isOwnedBy(CLIENT_ID, 10L)).thenReturn(true);
        when(valueOps.get("security:session-sm4:" + CLIENT_ID)).thenReturn(SM4_KEY);

        Map<String, Object> attrs = new HashMap<>();
        boolean ok = interceptor.beforeHandshake(
                new ServletServerHttpRequest(req),
                new ServletServerHttpResponse(new MockHttpServletResponse()),
                mock(WebSocketHandler.class),
                attrs);

        assertTrue(ok);
        assertEquals(10L, attrs.get("userId"));
        assertEquals(SM4_KEY, attrs.get(WebSocketCryptoSupport.ATTR_SM4_KEY));
    }

    @Test
    @DisplayName("风控已封禁账号建立 WebSocket 握手时必须直接拒绝")
    void rejectsRiskBlockedAccountHandshake() {
        RiskScoringApi riskScoringApi = mock(RiskScoringApi.class);
        when(dynamicConfigProvider.isRiskEnabled()).thenReturn(true);
        when(riskScoringApi.isBlocked(RiskPrincipal.ofUser(10L, "127.0.0.1"))).thenReturn(true);

        WebSocketHandshakeInterceptor wired = new WebSocketHandshakeInterceptor(
                tokenService, redisTemplate, sessionKeyManager, wsTicketService,
                dynamicConfigProvider, riskScoringApi, true);

        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("127.0.0.1");
        req.setParameter("ticket", VALID_TICKET);
        req.setParameter("clientId", CLIENT_ID);
        when(wsTicketService.consumeTicket(VALID_TICKET)).thenReturn(10L);

        Map<String, Object> attrs = new HashMap<>();
        boolean ok = wired.beforeHandshake(
                new ServletServerHttpRequest(req),
                new ServletServerHttpResponse(new MockHttpServletResponse()),
                mock(WebSocketHandler.class),
                attrs);

        assertFalse(ok, "被风控封禁的账号不得建立 WebSocket 长连接");
    }
}
