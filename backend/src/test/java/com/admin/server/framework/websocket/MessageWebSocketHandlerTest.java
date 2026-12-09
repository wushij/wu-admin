package com.admin.server.framework.websocket;

import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.RiskScoringApi;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("MessageWebSocketHandler 账号封禁强退断连测试")
class MessageWebSocketHandlerTest {

    @Test
    @DisplayName("closeUserSessions：主动关闭指定账号全部在线 WebSocket 长连接")
    void closeUserSessionsDisconnectsOpenSockets() throws Exception {
        WebSocketCryptoSupport crypto = mock(WebSocketCryptoSupport.class);
        MessageWebSocketHandler handler = new MessageWebSocketHandler(crypto);

        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attrs = new HashMap<>();
        attrs.put("userId", 88L);
        when(session.getAttributes()).thenReturn(attrs);
        when(session.isOpen()).thenReturn(true);

        handler.afterConnectionEstablished(session);
        assertTrue(handler.isOnline(88L));

        int closed = handler.closeUserSessions(88L, "账号已被风控封禁");
        assertEquals(1, closed);
        verify(session).close(any(CloseStatus.class));
        assertFalse(handler.isOnline(88L));
    }

    @Test
    @DisplayName("handleTextMessage：会话建立后账号被风控封禁时，收到消息立即踢断长连接")
    @SuppressWarnings("unchecked")
    void handleTextMessageDisconnectsWhenUserBlockedAfterHandshake() throws Exception {
        WebSocketCryptoSupport crypto = mock(WebSocketCryptoSupport.class);
        RiskScoringApi riskApi = mock(RiskScoringApi.class);
        ObjectProvider<RiskScoringApi> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(riskApi);

        MessageWebSocketHandler handler = new MessageWebSocketHandler(crypto, provider);
        WebSocketSession session = mock(WebSocketSession.class);
        Map<String, Object> attrs = new HashMap<>();
        attrs.put("userId", 99L);
        when(session.getAttributes()).thenReturn(attrs);
        when(session.isOpen()).thenReturn(true);

        handler.afterConnectionEstablished(session);
        when(riskApi.isBlocked(RiskPrincipal.ofUser(99L, null))).thenReturn(true);

        handler.handleTextMessage(session, new TextMessage("encrypted-ping"));

        verify(session).close(any(CloseStatus.class));
        verify(crypto, never()).decrypt(any(), any());
    }
}
