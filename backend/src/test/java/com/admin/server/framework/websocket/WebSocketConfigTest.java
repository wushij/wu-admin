package com.admin.server.framework.websocket;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistration;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("WebSocketConfig 跨域源白名单安全收紧测试")
class WebSocketConfigTest {

    @Test
    @DisplayName("未配置 app.cors.allowed-origins 时不得回退全放行 *")
    void emptyAllowedOriginsDoesNotFallbackToWildcard() {
        MessageWebSocketHandler handler = mock(MessageWebSocketHandler.class);
        WebSocketHandshakeInterceptor interceptor = mock(WebSocketHandshakeInterceptor.class);
        WebSocketHandlerRegistry registry = mock(WebSocketHandlerRegistry.class);
        WebSocketHandlerRegistration registration = mock(WebSocketHandlerRegistration.class);

        when(registry.addHandler(eq(handler), eq("/ws/message"))).thenReturn(registration);
        when(registration.addInterceptors(interceptor)).thenReturn(registration);
        when(registration.setAllowedOriginPatterns(any(String[].class))).thenReturn(registration);

        new WebSocketConfig(handler, interceptor, "  , ").registerWebSocketHandlers(registry);

        ArgumentCaptor<String[]> captor = ArgumentCaptor.forClass(String[].class);
        verify(registration).setAllowedOriginPatterns(captor.capture());
        assertArrayEquals(new String[0], captor.getValue(), "空白名单必须传空数组而非 *");
    }

    @Test
    @DisplayName("显式配置白名单时按清洗后的来源精确注册")
    void explicitAllowedOriginsAreRegisteredCleanly() {
        MessageWebSocketHandler handler = mock(MessageWebSocketHandler.class);
        WebSocketHandshakeInterceptor interceptor = mock(WebSocketHandshakeInterceptor.class);
        WebSocketHandlerRegistry registry = mock(WebSocketHandlerRegistry.class);
        WebSocketHandlerRegistration registration = mock(WebSocketHandlerRegistration.class);

        when(registry.addHandler(eq(handler), eq("/ws/message"))).thenReturn(registration);
        when(registration.addInterceptors(interceptor)).thenReturn(registration);
        when(registration.setAllowedOriginPatterns(any(String[].class))).thenReturn(registration);

        new WebSocketConfig(handler, interceptor, " https://wushij.com , https://app.wushij.com ")
                .registerWebSocketHandlers(registry);

        ArgumentCaptor<String[]> captor = ArgumentCaptor.forClass(String[].class);
        verify(registration).setAllowedOriginPatterns(captor.capture());
        assertArrayEquals(new String[]{"https://wushij.com", "https://app.wushij.com"}, captor.getValue());
    }
}
