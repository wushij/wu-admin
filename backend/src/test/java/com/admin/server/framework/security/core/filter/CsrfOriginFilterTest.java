package com.admin.server.framework.security.core.filter;

import com.admin.server.framework.web.core.ApiErrorResponseWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * CSRF 来源校验测试。
 *
 * <p>覆盖：读方法放行、无 Cookie 放行（Header 认证）、合法 Origin 放行、
 * 非法 Origin 拒绝、{@code Origin: null} 拒绝、豁免路径放行、无来源头放行。</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CSRF Origin 校验")
class CsrfOriginFilterTest {

    @Mock
    private HttpServletRequest request;
    @Mock
    private HttpServletResponse response;
    @Mock
    private FilterChain chain;
    @Mock
    private ApiErrorResponseWriter errorResponseWriter;

    @InjectMocks
    private CsrfOriginFilter filter;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(filter, "allowedOrigins", "http://localhost:3000");
        lenient().when(request.getScheme()).thenReturn("http");
        lenient().when(request.getServerName()).thenReturn("localhost");
        lenient().when(request.getServerPort()).thenReturn(8080);
        lenient().when(request.getRemoteAddr()).thenReturn("127.0.0.1");
        lenient().when(request.getServletPath()).thenReturn("/system/user");
    }

    @Test
    @DisplayName("GET 请求不校验")
    void getRequestPasses() throws Exception {
        when(request.getMethod()).thenReturn("GET");

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(errorResponseWriter, never()).write(any(), anyInt(), anyString());
    }

    @Test
    @DisplayName("无 Authorization Cookie 的写请求放行（移动端 Header 认证）")
    void writeWithoutCookiePasses() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getCookies()).thenReturn(null);

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("白名单来源的写请求放行")
    void allowedOriginPasses() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getCookies()).thenReturn(authCookie());
        when(request.getHeader("Origin")).thenReturn("http://localhost:3000");

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(errorResponseWriter, never()).write(any(), anyInt(), anyString());
    }

    @Test
    @DisplayName("同源写请求放行")
    void sameOriginPasses() throws Exception {
        when(request.getMethod()).thenReturn("PUT");
        when(request.getCookies()).thenReturn(authCookie());
        when(request.getHeader("Origin")).thenReturn("http://localhost:8080");

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("非法来源的写请求返回 403")
    void forbiddenOriginRejected() throws Exception {
        when(request.getMethod()).thenReturn("DELETE");
        when(request.getCookies()).thenReturn(authCookie());
        when(request.getHeader("Origin")).thenReturn("https://evil.example.com");

        filter.doFilterInternal(request, response, chain);

        verify(chain, never()).doFilter(request, response);
        verify(errorResponseWriter).write(eq(response), eq(403), contains("跨站来源"));
    }

    @Test
    @DisplayName("Origin 为字符串 null 时拒绝")
    void nullOriginRejected() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getCookies()).thenReturn(authCookie());
        when(request.getHeader("Origin")).thenReturn("null");

        filter.doFilterInternal(request, response, chain);

        verify(chain, never()).doFilter(request, response);
        verify(errorResponseWriter).write(eq(response), eq(403), anyString());
    }

    @Test
    @DisplayName("豁免路径（登录）不校验来源")
    void exemptPathPasses() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getCookies()).thenReturn(authCookie());
        when(request.getServletPath()).thenReturn("/auth/login");

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("既无 Origin 也无 Referer 时放行（非浏览器客户端）")
    void noOriginNoRefererPasses() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getCookies()).thenReturn(authCookie());
        when(request.getHeader("Origin")).thenReturn(null);
        when(request.getHeader("Referer")).thenReturn(null);

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    private Cookie[] authCookie() {
        return new Cookie[]{new Cookie("Authorization", "test-token")};
    }
}
