package com.admin.server.framework.web.core;

import com.admin.server.common.core.CommonResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 将 {@link CommonResult} 错误体写入 HTTP 响应（供 Security 过滤器链等 MVC Advice 之外的场景使用）。
 */
@Component
public class ApiErrorResponseWriter {

    private final ObjectMapper objectMapper;

    public ApiErrorResponseWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void write(HttpServletResponse response, int code, String message) throws IOException {
        response.setStatus(code);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        AiComplianceHeaders.applySecurityBlockHeaders(response, code);
        objectMapper.writeValue(response.getOutputStream(), CommonResult.error(code, message));
    }
}
