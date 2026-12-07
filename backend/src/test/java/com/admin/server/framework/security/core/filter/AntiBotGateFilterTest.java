package com.admin.server.framework.security.core.filter;

import com.admin.server.framework.web.core.ApiErrorResponseWriter;
import com.admin.server.framework.config.DynamicConfigProvider;
import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.RiskScoringApi;
import com.admin.server.framework.security.core.SliderChallengeVerifier;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("AntiBotGateFilter 单元测试")
class AntiBotGateFilterTest {

    private AntiBotGateFilter filter;
    private RiskScoringApi antiBotRiskService;
    private DynamicConfigProvider dynamicConfigProvider;
    private RedissonClient redissonClient;

    @BeforeEach
    void setUp() {
        antiBotRiskService = mock(RiskScoringApi.class);
        dynamicConfigProvider = mock(DynamicConfigProvider.class);
        redissonClient = mock(RedissonClient.class);
        // 生产类已改为构造器注入：参数顺序为 RiskScoringApi、ApiErrorResponseWriter、
        // DynamicConfigProvider、RedissonClient、SliderChallengeVerifier
        filter = new AntiBotGateFilter(
                antiBotRiskService,
                new ApiErrorResponseWriter(new ObjectMapper()),
                dynamicConfigProvider,
                redissonClient,
                mock(SliderChallengeVerifier.class));
        // 默认关闭行为识别与挑战，避免无关用例触发额外 Redis 交互
        lenient().when(dynamicConfigProvider.isRiskEnabled()).thenReturn(false);
        lenient().when(dynamicConfigProvider.isRiskBehaviorEnabled()).thenReturn(false);
        lenient().when(dynamicConfigProvider.isRiskChallengeEnabled()).thenReturn(false);
    }

    @Test
    @DisplayName("被封禁 IP 的 multipart 请求在门禁层直接 403")
    void blockedIpIsRejectedBeforeMultipart() throws Exception {
        when(dynamicConfigProvider.isRiskEnabled()).thenReturn(true);
        when(antiBotRiskService.isBlocked("1.2.3.4")).thenReturn(true);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod("POST");
        request.setRemoteAddr("1.2.3.4");
        request.setContentType("multipart/form-data; boundary=----test");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> invoked.set(true);

        filter.doFilterInternal(request, response, chain);

        assertEquals(403, response.getStatus());
        assertFalse(invoked.get());
    }

    @Test
    @DisplayName("风控总开关关闭时，已有的 IP 封禁标记不再拦截请求")
    void blockedIpIgnoredWhenRiskDisabled() throws Exception {
        when(dynamicConfigProvider.isRiskEnabled()).thenReturn(false);
        lenient().when(antiBotRiskService.isBlocked(anyString())).thenReturn(true);
        when(antiBotRiskService.matchBlockedUserAgent(any())).thenReturn(null);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("1.2.3.4");
        request.addHeader("User-Agent", "Mozilla/5.0");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> invoked.set(true);

        filter.doFilterInternal(request, response, chain);

        assertTrue(invoked.get());
        assertEquals(200, response.getStatus());
    }

    @Test
    @DisplayName("命中爬虫 UA 时记录风险分并 403")
    void blockedUaIsRejected() throws Exception {
        when(antiBotRiskService.isBlocked(anyString())).thenReturn(false);
        when(antiBotRiskService.matchBlockedUserAgent("python-requests/2.31.0")).thenReturn("python-requests");

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("User-Agent", "python-requests/2.31.0");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> invoked.set(true);

        filter.doFilterInternal(request, response, chain);

        assertEquals(403, response.getStatus());
        assertFalse(invoked.get());
        verify(antiBotRiskService).addRisk(any(RiskPrincipal.class), eq(40),
                eq("UA_BLOCK"), eq("BLOCKED"), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("风控存储故障时放行请求，避免静态资源与登录页不可用")
    void redisFailureFailsOpen() throws Exception {
        when(antiBotRiskService.isBlocked(anyString()))
                .thenThrow(new RuntimeException("redis down"));
        when(antiBotRiskService.matchBlockedUserAgent(any())).thenReturn(null);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("User-Agent", "Mozilla/5.0");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> invoked.set(true);

        filter.doFilterInternal(request, response, chain);

        assertTrue(invoked.get());
        assertEquals(200, response.getStatus());
    }

    @Test
    @DisplayName("正常浏览器请求继续执行过滤器链")
    void normalRequestPasses() throws Exception {
        when(antiBotRiskService.isBlocked(anyString())).thenReturn(false);
        when(antiBotRiskService.matchBlockedUserAgent(any())).thenReturn(null);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("User-Agent", "Mozilla/5.0");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);
        FilterChain chain = (req, res) -> invoked.set(true);

        filter.doFilterInternal(request, response, chain);

        assertTrue(invoked.get());
        assertEquals(200, response.getStatus());
    }
}
