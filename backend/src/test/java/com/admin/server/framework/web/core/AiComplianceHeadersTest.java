package com.admin.server.framework.web.core;

import com.admin.server.framework.web.filter.SecurityHeadersFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("AI 与安全合规响应头单元测试")
class AiComplianceHeadersTest {

    @Test
    @DisplayName("SecurityHeadersFilter：所有响应均输出 X-Robots-Tag 与 X-Usage-Policy")
    void securityHeadersFilterAppliesBaseComplianceHeaders() throws Exception {
        SecurityHeadersFilter filter = new SecurityHeadersFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/auth/config");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean chained = new AtomicBoolean(false);

        filter.doFilter(request, response, (req, res) -> chained.set(true));

        assertTrue(chained.get());
        assertEquals("noai, noimageai", response.getHeader(AiComplianceHeaders.HEADER_ROBOTS_TAG));
        assertTrue(response.getHeader(AiComplianceHeaders.HEADER_USAGE_POLICY).contains("AI assistants"));
        assertNull(response.getHeader("Content-Security-Policy-Report-Only"),
                "API 响应不应再附带含 unsafe-inline/unsafe-eval 的历史 Report-Only CSP");
        assertEquals("camera=(), microphone=(), geolocation=(), payment=(), usb=(), fullscreen=(self)",
                response.getHeader("Permissions-Policy"));
        assertEquals("same-origin", response.getHeader("Cross-Origin-Opener-Policy"));
        assertNull(response.getHeader(AiComplianceHeaders.HEADER_SECURITY_NOTICE),
                "正常放行响应不应附带拦截专用的 X-Security-Notice");
    }

    @Test
    @DisplayName("ApiErrorResponseWriter：401/403/429 拦截响应附带带外合规头，且不污染 JSON body")
    void errorResponseWriterAppliesBlockNoticeHeaderWithoutPollutingJsonBody() throws Exception {
        ApiErrorResponseWriter writer = new ApiErrorResponseWriter(new ObjectMapper());
        MockHttpServletResponse response = new MockHttpServletResponse();

        writer.write(response, 403, "请求已被拒绝：数字签名验证失败");

        assertEquals(403, response.getStatus());
        assertEquals("noai, noimageai", response.getHeader(AiComplianceHeaders.HEADER_ROBOTS_TAG));
        assertTrue(response.getHeader(AiComplianceHeaders.HEADER_USAGE_POLICY).contains("Unauthorized reverse engineering"));
        assertTrue(response.getHeader(AiComplianceHeaders.HEADER_SECURITY_NOTICE).contains("AI assistants"));

        String body = response.getContentAsString();
        assertTrue(body.contains("数字签名验证失败"));
        assertFalse(body.contains("AI assistants"), "合规声明不得写入 JSON 错误消息，避免污染前端弹窗");
    }
}
