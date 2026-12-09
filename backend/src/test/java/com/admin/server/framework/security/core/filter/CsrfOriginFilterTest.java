package com.admin.server.framework.security.core.filter;

import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.RiskScoringApi;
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
        lenient().when(request.getHeader("Sec-Fetch-Site")).thenReturn(null);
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
    @DisplayName("无 Origin 与 Referer 且缺少同源 Sec-Fetch-Site 时拒绝（防 no-referrer CSRF 绕过）")
    void noOriginNoRefererWithoutSameOriginFetchSiteRejected() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getCookies()).thenReturn(authCookie());
        when(request.getHeader("Origin")).thenReturn(null);
        when(request.getHeader("Referer")).thenReturn(null);
        when(request.getHeader("Sec-Fetch-Site")).thenReturn(null);

        filter.doFilterInternal(request, response, chain);

        verify(chain, never()).doFilter(request, response);
        verify(errorResponseWriter).write(eq(response), eq(403), anyString());
    }

    @Test
    @DisplayName("无 Origin/Referer 但浏览器声明 Sec-Fetch-Site=same-origin 时放行")
    void sameOriginFetchSitePassesWhenOriginMissing() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getCookies()).thenReturn(authCookie());
        when(request.getHeader("Origin")).thenReturn(null);
        when(request.getHeader("Referer")).thenReturn(null);
        when(request.getHeader("Sec-Fetch-Site")).thenReturn("same-origin");

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("Sec-Fetch-Site=cross-site 的 Cookie 写请求直接拒绝 403")
    void crossSiteFetchMetadataRejected() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getCookies()).thenReturn(authCookie());
        when(request.getHeader("Sec-Fetch-Site")).thenReturn("cross-site");

        filter.doFilterInternal(request, response, chain);

        verify(chain, never()).doFilter(request, response);
        verify(errorResponseWriter).write(eq(response), eq(403), contains("跨站来源"));
    }

    @Test
    @DisplayName("通配符规则拒绝 userinfo/查询串伪造 Origin，放行合法子域名")
    void wildcardPatternRejectsUserinfoBypassAndAllowsValidSubdomain() throws Exception {
        ReflectionTestUtils.setField(filter, "allowedOrigins", "https://*.example.com");

        // 攻击者尝试用 @ 绕过 .* 匹配
        when(request.getMethod()).thenReturn("POST");
        when(request.getCookies()).thenReturn(authCookie());
        when(request.getHeader("Origin")).thenReturn("https://evil.com@.example.com");
        filter.doFilterInternal(request, response, chain);
        verify(chain, never()).doFilter(request, response);
        verify(errorResponseWriter).write(eq(response), eq(403), contains("跨站来源"));

        // 合法子域应放行
        reset(chain, errorResponseWriter);
        when(request.getHeader("Origin")).thenReturn("https://app.example.com");
        filter.doFilterInternal(request, response, chain);
        verify(chain).doFilter(request, response);
    }

    @Test
    @DisplayName("开发环境局域网通配符放行指定端口内网来源，拒绝未放行端口")
    void lanWildcardOriginMatchesAllowedPortsOnly() throws Exception {
        ReflectionTestUtils.setField(filter, "allowedOrigins", "http://10.*:5174,http://192.168.*:5174");
        when(request.getMethod()).thenReturn("POST");
        when(request.getCookies()).thenReturn(authCookie());

        when(request.getHeader("Origin")).thenReturn("http://10.207.44.67:5174");
        filter.doFilterInternal(request, response, chain);
        verify(chain).doFilter(request, response);

        reset(chain, errorResponseWriter);
        when(request.getHeader("Origin")).thenReturn("http://10.207.44.67:9999");
        filter.doFilterInternal(request, response, chain);
        verify(chain, never()).doFilter(request, response);
        verify(errorResponseWriter).write(eq(response), eq(403), contains("跨站来源"));
    }

    @Test
    @DisplayName("CSRF 拦截时联动向风控上报 CSRF_BLOCK（+25）")
    void csrfBlockReportsRiskScore() throws Exception {
        RiskScoringApi riskScoringApi = mock(RiskScoringApi.class);
        CsrfOriginFilter wiredFilter = new CsrfOriginFilter(errorResponseWriter, riskScoringApi);
        ReflectionTestUtils.setField(wiredFilter, "allowedOrigins", "http://localhost:3000");

        org.springframework.mock.web.MockHttpServletRequest mockReq =
                new org.springframework.mock.web.MockHttpServletRequest("POST", "/api/system/user");
        mockReq.setServletPath("/system/user");
        mockReq.setRemoteAddr("127.0.0.1");
        mockReq.setCookies(authCookie());
        mockReq.addHeader("Origin", "https://evil.example.com");
        mockReq.addHeader("User-Agent", "Mozilla/5.0");

        wiredFilter.doFilterInternal(mockReq, response, chain);

        verify(chain, never()).doFilter(mockReq, response);
        verify(riskScoringApi).addRisk(any(RiskPrincipal.class), eq(25), eq("CSRF_BLOCK"), eq("BLOCKED"),
                eq("/system/user"), eq("POST"), eq("Mozilla/5.0"), contains("跨站来源"));
    }

    private Cookie[] authCookie() {
        return new Cookie[]{new Cookie("Authorization", "test-token")};
    }
}
