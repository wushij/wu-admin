package com.admin.server.platform.security.interfaces.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.exception.BusinessException;
import com.admin.server.framework.log.core.OperLogContext;
import com.admin.server.platform.security.application.AntiBotRiskService;
import com.admin.server.platform.security.application.RiskAlertNotifier;
import com.admin.server.platform.security.application.SecurityEventService;
import com.admin.server.platform.security.application.port.SecurityUserPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("SecurityRiskController 手动封禁防自封与审计测试")
class SecurityRiskControllerTest {

    private SecurityEventService securityEventService;
    private AntiBotRiskService antiBotRiskService;
    private SecurityRiskController controller;

    @BeforeEach
    void setUp() {
        securityEventService = mock(SecurityEventService.class);
        antiBotRiskService = mock(AntiBotRiskService.class);
        controller = new SecurityRiskController(securityEventService, antiBotRiskService);
    }

    @Test
    @DisplayName("手动封禁：禁止封禁当前请求 IP，防止管理员自锁")
    void blockRejectsCurrentRequestIp() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/system/security/block");
        request.setRemoteAddr("203.0.113.10");

        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::isLogin).thenReturn(true);
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(1L);

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> controller.block("203.0.113.10", 3600L, "测试", request));
            assertEquals(400, ex.getCode());
            assertTrue(ex.getMessage().contains("当前访问 IP"));
            verify(antiBotRiskService, never()).blockPrincipal(anyString(), anyLong(), anyString());
        }
    }

    @Test
    @DisplayName("手动封禁：禁止封禁当前登录管理员账号")
    void blockRejectsCurrentLoginAccount() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/system/security/block");
        request.setRemoteAddr("203.0.113.10");

        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::isLogin).thenReturn(true);
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(42L);

            BusinessException ex = assertThrows(BusinessException.class,
                    () -> controller.block("user:42", 3600L, "误点", request));
            assertEquals(400, ex.getCode());
            assertTrue(ex.getMessage().contains("当前登录账号"));
            verify(antiBotRiskService, never()).blockPrincipal(anyString(), anyLong(), anyString());
        }
    }

    @Test
    @DisplayName("手动封禁：封禁时长小于 60 秒或大于 365 天时拒绝")
    void blockRejectsInvalidDuration() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/system/security/block");
        request.setRemoteAddr("203.0.113.10");

        BusinessException tooShort = assertThrows(BusinessException.class,
                () -> controller.block("1.2.3.4", 10L, "短", request));
        assertEquals(400, tooShort.getCode());

        BusinessException tooLong = assertThrows(BusinessException.class,
                () -> controller.block("1.2.3.4", 366L * 86400L, "长", request));
        assertEquals(400, tooLong.getCode());
    }

    @Test
    @DisplayName("手动封禁与解封成功时均记录 MANUAL_BLOCK / MANUAL_UNBLOCK 审计事件")
    void blockAndUnblockRecordManualAudit() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/system/security/block");
        request.setRemoteAddr("203.0.113.10");
        request.addHeader("User-Agent", "Mozilla/5.0");

        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::isLogin).thenReturn(true);
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(1L);

            CommonResult<Boolean> blockRes = controller.block("9.8.7.6", 7200L, "恶意扫描", request);
            assertTrue(Boolean.TRUE.equals(blockRes.getData()));
            verify(antiBotRiskService).blockPrincipal("ip:9.8.7.6", 7200L, "恶意扫描");
            verify(antiBotRiskService).recordManualAudit(eq("ip:9.8.7.6"), eq("203.0.113.10"),
                    eq("MANUAL_BLOCK"), eq("FORBIDDEN"), anyString(), eq("Mozilla/5.0"), contains("7200"));

            CommonResult<Boolean> unblockRes = controller.unblock("ip:9.8.7.6", true, request);
            assertTrue(Boolean.TRUE.equals(unblockRes.getData()));
            verify(antiBotRiskService).unblockPrincipal("ip:9.8.7.6", true);
            verify(antiBotRiskService).recordManualAudit(eq("ip:9.8.7.6"), eq("203.0.113.10"),
                    eq("MANUAL_UNBLOCK"), eq("WARNING"), anyString(), eq("Mozilla/5.0"), contains("resetRisk=true"));
        }
    }

    @Test
    @DisplayName("手动封禁：拒绝非法主体、::1 等价自封及白名单内 IP 假封禁")
    void blockRejectsInvalidTargetIpv6SelfBlockAndWhitelistedIp() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/system/security/block");
        request.setRemoteAddr("127.0.0.1");

        // 非法主体格式（拒绝写垃圾 Redis Key）
        assertEquals(400, assertThrows(BusinessException.class,
                () -> controller.block("user:abc", 3600L, "非法", request)).getCode());
        assertEquals(400, assertThrows(BusinessException.class,
                () -> controller.block("ip:", 3600L, "非法", request)).getCode());

        // IPv6 ::1 归一化等价于当前请求 IP 127.0.0.1，防自封拦截
        BusinessException selfIpv6Ex = assertThrows(BusinessException.class,
                () -> controller.block("::1", 3600L, "绕过自封", request));
        assertTrue(selfIpv6Ex.getMessage().contains("当前访问 IP"));

        // 白名单 IP 禁止假封禁
        when(antiBotRiskService.isIpWhitelisted("10.0.0.5")).thenReturn(true);
        BusinessException whitelistEx = assertThrows(BusinessException.class,
                () -> controller.block("10.0.0.5", 3600L, "误点", request));
        assertTrue(whitelistEx.getMessage().contains("白名单"));
    }

    @Test
    @DisplayName("testWebhook：调用 RiskAlertNotifier 同步发送测试告警")
    @SuppressWarnings("unchecked")
    void testWebhookInvokesNotifier() {
        RiskAlertNotifier notifier = mock(RiskAlertNotifier.class);
        ObjectProvider<RiskAlertNotifier> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(notifier);
        SecurityRiskController wired = new SecurityRiskController(securityEventService, antiBotRiskService, provider);

        CommonResult<Boolean> res = wired.testWebhook(Map.of("webhookUrl", "https://oapi.dingtalk.com/robot/send?access_token=abc"));
        assertTrue(Boolean.TRUE.equals(res.getData()));
        verify(notifier).sendTestAlert("https://oapi.dingtalk.com/robot/send?access_token=abc");
    }

    @Test
    @DisplayName("手动封禁/解封：支持直接按用户名映射 user:<id> 并在操作日志中展示用户名")
    @SuppressWarnings("unchecked")
    void blockAndUnblockSupportUsernameAndDisplayUsernameInAudit() {
        SecurityUserPort userPort = mock(SecurityUserPort.class);
        SecurityUserPort.UserInfo zhangsan = new SecurityUserPort.UserInfo(2L, "zhangsan", "张三");
        when(userPort.findByUsername("zhangsan")).thenReturn(zhangsan);
        when(userPort.getUsers(any())).thenReturn(Map.of(2L, zhangsan));

        ObjectProvider<SecurityUserPort> userPortProvider = mock(ObjectProvider.class);
        when(userPortProvider.getIfAvailable()).thenReturn(userPort);

        SecurityRiskController wired = new SecurityRiskController(
                securityEventService, antiBotRiskService, null, userPortProvider);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/system/security/block");
        request.setRemoteAddr("203.0.113.10");
        request.addHeader("User-Agent", "Mozilla/5.0");

        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::isLogin).thenReturn(true);
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(1L);

            OperLogContext.clear();
            CommonResult<Boolean> blockRes = wired.block("zhangsan", 3600L, "测试封禁", request);
            assertTrue(Boolean.TRUE.equals(blockRes.getData()));
            verify(antiBotRiskService).blockPrincipal("user:2", 3600L, "测试封禁");
            assertEquals("封禁主体「zhangsan（user:2）」，时长 3600 秒，原因：测试封禁", OperLogContext.getAction());
            verify(antiBotRiskService).recordManualAudit(eq("user:2"), eq("203.0.113.10"),
                    eq("MANUAL_BLOCK"), eq("FORBIDDEN"), anyString(), eq("Mozilla/5.0"),
                    contains("zhangsan（user:2）"));

            OperLogContext.clear();
            CommonResult<Boolean> unblockRes = wired.unblock("user:2", true, request);
            assertTrue(Boolean.TRUE.equals(unblockRes.getData()));
            verify(antiBotRiskService).unblockPrincipal("user:2", true);
            assertEquals("解除封禁主体「zhangsan（user:2）」，并清零风险分", OperLogContext.getAction());
            verify(antiBotRiskService).recordManualAudit(eq("user:2"), eq("203.0.113.10"),
                    eq("MANUAL_UNBLOCK"), eq("WARNING"), anyString(), eq("Mozilla/5.0"),
                    contains("zhangsan（user:2）"));

            // 不存在的用户名应被拒绝 400
            assertEquals(400, assertThrows(BusinessException.class,
                    () -> wired.block("no_such_user", 3600L, "非法", request)).getCode());

            // 传入自己的用户名时应触发防自封
            SecurityUserPort.UserInfo admin = new SecurityUserPort.UserInfo(1L, "admin", "管理员");
            when(userPort.findByUsername("admin")).thenReturn(admin);
            assertEquals(400, assertThrows(BusinessException.class,
                    () -> wired.block("admin", 3600L, "自封", request)).getCode());
        } finally {
            OperLogContext.clear();
        }
    }
}
