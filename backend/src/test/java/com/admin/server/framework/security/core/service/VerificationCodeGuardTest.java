package com.admin.server.framework.security.core.service;

import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.RiskScoringApi;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("VerificationCodeGuard 单元测试")
class VerificationCodeGuardTest {

    @Mock
    private RedissonClient redissonClient;

    @InjectMocks
    private VerificationCodeGuard verificationCodeGuard;

    @Test
    @DisplayName("失败次数达到 5 次后直接拒绝，不再继续比对验证码")
    void checkRejectsAfterMaxFailures() {
        RAtomicLong counter = mock(RAtomicLong.class);
        when(counter.get()).thenReturn(5L);
        when(redissonClient.getAtomicLong(anyString())).thenReturn(counter);

        assertEquals("验证码错误次数过多，请重新获取验证码",
                verificationCodeGuard.check("sms-login", "13800000000"));
    }

    @Test
    @DisplayName("失败次数未达上限时允许继续校验")
    void checkAllowsBelowMaxFailures() {
        RAtomicLong counter = mock(RAtomicLong.class);
        when(counter.get()).thenReturn(4L);
        when(redissonClient.getAtomicLong(anyString())).thenReturn(counter);

        assertNull(verificationCodeGuard.check("sms-login", "13800000000"));
    }

    @Test
    @DisplayName("记录第 5 次失败时返回上限提示")
    void recordFailureReturnsLimitMessageAtFifthFailure() {
        RAtomicLong counter = mock(RAtomicLong.class);
        when(counter.incrementAndGet()).thenReturn(5L);
        when(redissonClient.getAtomicLong(anyString())).thenReturn(counter);

        assertEquals("验证码错误次数过多，请重新获取验证码",
                verificationCodeGuard.recordFailure("email", "user@example.com"));
    }

    @Test
    @DisplayName("验证成功后清除失败计数")
    void clearDeletesFailCounter() {
        @SuppressWarnings("unchecked")
        RBucket<String> bucket = mock(RBucket.class);
        when(redissonClient.<String>getBucket(anyString())).thenReturn(bucket);

        verificationCodeGuard.clear("sms-reset", "user:1");

        verify(bucket).delete();
    }

    @Test
    @DisplayName("同一 IP 每分钟超过 20 次验证请求时拒绝")
    void checkIpLimitRejectsOverLimit() {
        RAtomicLong counter = mock(RAtomicLong.class);
        when(counter.incrementAndGet()).thenReturn(21L);
        when(redissonClient.getAtomicLong(anyString())).thenReturn(counter);

        assertEquals("验证过于频繁，请稍后再试",
                verificationCodeGuard.checkIpLimit("sms-verify", "1.2.3.4"));
    }

    @Test
    @DisplayName("验证码爆破触顶与 IP 频控超限时联动上报 CODE_BRUTE_FORCE，且绝不泄露手机号明文")
    void bruteForceReportsRiskWithoutLeakingPii() {
        RiskScoringApi riskScoringApi = mock(RiskScoringApi.class);
        VerificationCodeGuard wiredGuard = new VerificationCodeGuard(redissonClient, riskScoringApi);

        RAtomicLong ipCounter = mock(RAtomicLong.class);
        when(ipCounter.incrementAndGet()).thenReturn(21L);
        when(redissonClient.getAtomicLong(contains(":ip:"))).thenReturn(ipCounter);

        assertEquals("验证过于频繁，请稍后再试", wiredGuard.checkIpLimit("sms-login", "11.22.33.44"));
        verify(riskScoringApi).addRisk(eq(RiskPrincipal.ofIp("11.22.33.44")), eq(25),
                eq("CODE_BRUTE_FORCE"), eq("WARNING"), any(), any(), any(), contains("频率超限"));

        // 手机号失败达 5 次：应从当前请求上下文提取真实 IP，而不是把手机号拼进主体 Key
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
        req.setRemoteAddr("55.66.77.88");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
        try {
            RAtomicLong failCounter = mock(RAtomicLong.class);
            when(failCounter.incrementAndGet()).thenReturn(5L);
            when(redissonClient.getAtomicLong(contains("auth:verify:fail:"))).thenReturn(failCounter);

            wiredGuard.recordFailure("sms-login", "13800138000");

            ArgumentCaptor<RiskPrincipal> captor = ArgumentCaptor.forClass(RiskPrincipal.class);
            verify(riskScoringApi, times(2)).addRisk(captor.capture(), eq(25),
                    eq("CODE_BRUTE_FORCE"), eq("WARNING"), any(), any(), any(), anyString());
            RiskPrincipal secondPrincipal = captor.getAllValues().get(1);
            assertEquals("ip:55.66.77.88", secondPrincipal.key());
            assertFalse(secondPrincipal.key().contains("13800138000"));
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }
}
