package com.admin.server.framework.security.core.filter;

import com.admin.server.framework.config.DynamicConfigProvider;
import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.RiskScoringApi;
import com.admin.server.framework.web.core.ApiErrorResponseWriter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("RequestRateLimitFilter 单元测试")
class RequestRateLimitFilterTest {

    private RequestRateLimitFilter filter;
    private StringRedisTemplate stringRedisTemplate;
    private DynamicConfigProvider systemConfigHelper;

    @BeforeEach
    void setUp() {
        stringRedisTemplate = mock(StringRedisTemplate.class);
        systemConfigHelper = mock(DynamicConfigProvider.class);
        // 生产类已改为构造器注入：StringRedisTemplate、DynamicConfigProvider、ApiErrorResponseWriter
        filter = new RequestRateLimitFilter(
                stringRedisTemplate,
                systemConfigHelper,
                new ApiErrorResponseWriter(new ObjectMapper()));
    }

    /** 模拟 Lua 脚本返回的窗口内计数 */
    private void stubWindowCount(Long count) {
        when(stringRedisTemplate.execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), any(Object[].class)))
                .thenReturn(count);
    }

    @Test
    @DisplayName("同一 IP 超过业务 API 配额时返回 429")
    void rejectsOverLimitApiRequest() throws Exception {
        when(systemConfigHelper.getApiPerIpMinute()).thenReturn(1);
        stubWindowCount(2L);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setRequestURI("/api/system/user/list");
        request.setRemoteAddr("1.2.3.4");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> invoked.set(true);

        filter.doFilterInternal(request, response, chain);

        assertEquals(429, response.getStatus());
        assertFalse(invoked.get());
    }

    @Test
    @DisplayName("未超过配额时继续执行过滤器链")
    void allowsUnderLimitRequest() throws Exception {
        when(systemConfigHelper.getApiPerIpMinute()).thenReturn(10);
        stubWindowCount(3L);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setRequestURI("/api/system/user/list");
        request.setRemoteAddr("1.2.3.4");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> invoked.set(true);

        filter.doFilterInternal(request, response, chain);

        assertTrue(invoked.get());
        assertEquals(200, response.getStatus());
    }

    @Test
    @DisplayName("配额为 0 时不限流，也不访问 Redis")
    void skipsWhenLimitDisabled() throws Exception {
        when(systemConfigHelper.getApiPerIpMinute()).thenReturn(0);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setRequestURI("/api/system/user/list");
        request.setRemoteAddr("1.2.3.4");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> invoked.set(true);

        filter.doFilterInternal(request, response, chain);

        assertTrue(invoked.get());
    }

    @Test
    @DisplayName("Redis 异常时 fail-open，保证站点可用")
    void failsOpenWhenRedisUnavailable() throws Exception {
        when(systemConfigHelper.getApiPerIpMinute()).thenReturn(1);
        when(stringRedisTemplate.execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), any(Object[].class)))
                .thenThrow(new IllegalStateException("redis down"));

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setRequestURI("/api/system/user/list");
        request.setRemoteAddr("1.2.3.4");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> invoked.set(true);

        filter.doFilterInternal(request, response, chain);

        assertTrue(invoked.get());
    }

    @Test
    @DisplayName("认证接口与文件访问分别使用独立配额分组")
    void usesSeparateGroups() throws Exception {
        when(systemConfigHelper.getAuthPerIpMinute()).thenReturn(2);
        stubWindowCount(1L);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setRequestURI("/api/auth/login");
        request.setRemoteAddr("1.2.3.4");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> invoked.set(true);

        filter.doFilterInternal(request, response, chain);

        assertTrue(invoked.get());
        // 认证分组命中后不应继续读取通用 API 配额
        org.mockito.Mockito.verify(systemConfigHelper).getAuthPerIpMinute();
        org.mockito.Mockito.verify(systemConfigHelper, org.mockito.Mockito.never()).getApiPerIpMinute();
    }

    @Test
    @DisplayName("文件直出和 OPTIONS 预检不参与应用层限流")
    void skipsFileDirectAndOptions() {
        MockHttpServletRequest fileRequest = new MockHttpServletRequest();
        fileRequest.setMethod("GET");
        fileRequest.setRequestURI("/api/files/2026/10/a.png");
        assertTrue(filter.shouldNotFilter(fileRequest));

        MockHttpServletRequest optionsRequest = new MockHttpServletRequest();
        optionsRequest.setMethod("OPTIONS");
        optionsRequest.setRequestURI("/api/system/user/list");
        assertTrue(filter.shouldNotFilter(optionsRequest));
    }

    @Test
    @DisplayName("双斜杠 //api/auth/login 规范化后仍命中 auth 限流分组，无法绕过或降级")
    void doubleSlashAuthPathCannotBypassGroup() throws Exception {
        when(systemConfigHelper.getAuthPerIpMinute()).thenReturn(2);
        stubWindowCount(1L);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "//api//auth/login");
        request.setRemoteAddr("1.2.3.4");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);

        filter.doFilterInternal(request, response, (req, res) -> invoked.set(true));

        assertTrue(invoked.get());
        verify(systemConfigHelper).getAuthPerIpMinute();
        verify(systemConfigHelper, never()).getApiPerIpMinute();
    }

    @Test
    @DisplayName("触发 429 限流时联动向风控上报 RATE_LIMIT（+15）")
    @SuppressWarnings("unchecked")
    void overLimitReportsRateLimitRisk() throws Exception {
        RiskScoringApi riskScoringApi = mock(RiskScoringApi.class);
        RequestRateLimitFilter wiredFilter = new RequestRateLimitFilter(
                stringRedisTemplate, systemConfigHelper, new ApiErrorResponseWriter(new ObjectMapper()), riskScoringApi);
        when(systemConfigHelper.getApiPerIpMinute()).thenReturn(5);
        when(systemConfigHelper.isRiskEnabled()).thenReturn(true);
        stubWindowCount(6L);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
        when(valueOps.setIfAbsent(anyString(), eq("1"), org.mockito.ArgumentMatchers.anyLong(), eq(TimeUnit.SECONDS)))
                .thenReturn(true);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/user/list");
        request.setRemoteAddr("5.5.5.5");
        request.addHeader("User-Agent", "Mozilla/5.0");
        MockHttpServletResponse response = new MockHttpServletResponse();

        wiredFilter.doFilterInternal(request, response, (req, res) -> {});

        assertEquals(429, response.getStatus());
        verify(riskScoringApi).addRisk(any(RiskPrincipal.class), eq(15), eq("RATE_LIMIT"), eq("BLOCKED"),
                eq("/api/system/user/list"), eq("GET"), eq("Mozilla/5.0"), anyString());
    }

    @Test
    @DisplayName("白名单 IP 豁免限流检查，不访问 Redis")
    void whitelistedIpSkipsRateLimit() throws Exception {
        RiskScoringApi riskScoringApi = mock(RiskScoringApi.class);
        when(riskScoringApi.isIpWhitelisted("10.0.0.9")).thenReturn(true);
        RequestRateLimitFilter wiredFilter = new RequestRateLimitFilter(
                stringRedisTemplate, systemConfigHelper, new ApiErrorResponseWriter(new ObjectMapper()), riskScoringApi);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/user/list");
        request.setRemoteAddr("10.0.0.9");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);

        wiredFilter.doFilterInternal(request, response, (req, res) -> invoked.set(true));

        assertTrue(invoked.get());
        verify(stringRedisTemplate, never()).execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), any(Object[].class));
    }

    @Test
    @DisplayName("登录态请求在 IP 限流基础上叠加 user:<id> 账号维度限流，防止换代理池刷接口")
    void authenticatedRequestEnforcesUserDimensionRateLimit() throws Exception {
        when(systemConfigHelper.getApiPerIpMinute()).thenReturn(10);
        // 第一次对 IP 检查通过（返回 2 <= 10），第二次对 user:88 检查超限（返回 11 > 10）
        when(stringRedisTemplate.execute(ArgumentMatchers.<RedisScript<Long>>any(), anyList(), any(Object[].class)))
                .thenReturn(2L, 11L);

        try (var stp = org.mockito.Mockito.mockStatic(cn.dev33.satoken.stp.StpUtil.class)) {
            stp.when(() -> cn.dev33.satoken.stp.StpUtil.getLoginIdByToken("tk-88")).thenReturn("88");

            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/user/list");
            request.setRemoteAddr("9.9.9.1");
            request.addHeader("Authorization", "tk-88");
            MockHttpServletResponse response = new MockHttpServletResponse();
            AtomicBoolean invoked = new AtomicBoolean(false);

            filter.doFilterInternal(request, response, (req, res) -> invoked.set(true));

            assertEquals(429, response.getStatus());
            assertFalse(invoked.get());
        }
    }

    @Test
    @DisplayName("限流脚本源码采用先判 ZCARD 再 ZADD 策略，避免 429 拒绝写入导致死锁与 BigKey")
    void luaScriptChecksBeforeAdding() throws Exception {
        var field = RequestRateLimitFilter.class.getDeclaredField("SLIDING_WINDOW_SCRIPT");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        RedisScript<Long> script = (RedisScript<Long>) field.get(null);
        String lua = script.getScriptAsString();
        int zcardIdx = lua.indexOf("ZCARD");
        int zaddIdx = lua.indexOf("ZADD");
        assertTrue(zcardIdx > 0 && zaddIdx > zcardIdx, "ZCARD 检查必须先于 ZADD 写入");
    }
}
