package com.admin.server.platform.iam.interfaces.controller;

import com.admin.server.framework.security.core.Sm2EnvelopeService;
import com.admin.server.framework.security.core.service.SessionKeyManager;
import com.admin.server.framework.security.core.service.VerificationCodeGuard;
import com.admin.server.framework.websocket.WsTicketService;
import com.admin.server.platform.config.api.AuthConfigPort;
import com.admin.server.platform.iam.application.auth.AuthForgotPasswordService;
import com.admin.server.platform.iam.application.auth.AuthService;
import com.admin.server.platform.iam.application.auth.SliderCaptchaService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * 登录响应 token 暴露策略测试。
 *
 * <p>Web 端凭证只走 HttpOnly Cookie，响应体不得出现 token；
 * 只有显式声明为 App/小程序的客户端才允许在响应体返回。</p>
 */
@DisplayName("登录响应 token 暴露策略")
class AuthControllerTokenExposureTest {

    /**
     * 生产类已改为构造器注入；本用例只验证平台判定，依赖全部以 mock 占位。
     * 参数顺序：AuthService、AuthForgotPasswordService、AuthConfigPort、SessionKeyManager、
     * VerificationCodeGuard、Sm2EnvelopeService、WsTicketService、SliderCaptchaService
     */
    private final AuthController controller = new AuthController(
            mock(AuthService.class),
            mock(AuthForgotPasswordService.class),
            mock(AuthConfigPort.class),
            mock(SessionKeyManager.class),
            mock(VerificationCodeGuard.class),
            mock(Sm2EnvelopeService.class),
            mock(WsTicketService.class),
            mock(SliderCaptchaService.class));

    @Test
    @DisplayName("未声明平台（Web）不返回 token")
    void webClientDoesNotExposeToken() {
        assertFalse(controller.exposeTokenToClient(new MockHttpServletRequest()));
    }

    @Test
    @DisplayName("App 客户端返回 token")
    void appClientExposesToken() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Client-Platform", "app");
        assertTrue(controller.exposeTokenToClient(request));
    }

    @Test
    @DisplayName("小程序客户端返回 token")
    void miniClientExposesToken() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Client-Platform", "mini");
        assertTrue(controller.exposeTokenToClient(request));
    }

    @Test
    @DisplayName("显式声明 web 或未知平台不返回 token")
    void explicitWebOrUnknownDoesNotExposeToken() {
        MockHttpServletRequest web = new MockHttpServletRequest();
        web.addHeader("X-Client-Platform", "web");
        assertFalse(controller.exposeTokenToClient(web));

        MockHttpServletRequest unknown = new MockHttpServletRequest();
        unknown.addHeader("X-Client-Platform", "desktop");
        assertFalse(controller.exposeTokenToClient(unknown));
    }
}
