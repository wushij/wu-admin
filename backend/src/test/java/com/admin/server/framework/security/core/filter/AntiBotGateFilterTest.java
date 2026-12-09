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
import org.redisson.api.RBucket;
import org.redisson.api.RScoredSortedSet;
import org.redisson.api.RedissonClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("AntiBotGateFilter 单元测试")
class AntiBotGateFilterTest {

    private AntiBotGateFilter filter;
    private RiskScoringApi antiBotRiskService;
    private DynamicConfigProvider dynamicConfigProvider;
    private RedissonClient redissonClient;
    private SliderChallengeVerifier sliderChallengeVerifier;

    @BeforeEach
    void setUp() {
        antiBotRiskService = mock(RiskScoringApi.class);
        dynamicConfigProvider = mock(DynamicConfigProvider.class);
        redissonClient = mock(RedissonClient.class);
        sliderChallengeVerifier = mock(SliderChallengeVerifier.class);
        // 生产类已改为构造器注入：参数顺序为 RiskScoringApi、ApiErrorResponseWriter、
        // DynamicConfigProvider、RedissonClient、SliderChallengeVerifier
        filter = new AntiBotGateFilter(
                antiBotRiskService,
                new ApiErrorResponseWriter(new ObjectMapper()),
                dynamicConfigProvider,
                redissonClient,
                sliderChallengeVerifier);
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
        when(dynamicConfigProvider.isRiskEnabled()).thenReturn(true);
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

    @Test
    @DisplayName("风控总开关关闭时，即使命中爬虫 UA 也不应拦截")
    void blockedUaIgnoredWhenRiskDisabled() throws Exception {
        when(dynamicConfigProvider.isRiskEnabled()).thenReturn(false);
        lenient().when(antiBotRiskService.matchBlockedUserAgent("python-requests/2.31.0")).thenReturn("python-requests");

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/user/page");
        request.setRemoteAddr("10.0.0.2");
        request.addHeader("User-Agent", "python-requests/2.31.0");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);

        filter.doFilterInternal(request, response, (req, res) -> invoked.set(true));

        assertTrue(invoked.get());
        assertEquals(200, response.getStatus());
        verify(antiBotRiskService, never()).addRisk(any(), any(Integer.class), anyString(), anyString(),
                any(), any(), any(), any());
    }

    @Test
    @DisplayName("风控 IP 白名单命中时直接放行，跳过封禁与 UA 检查")
    void whitelistedIpBypassesGate() throws Exception {
        when(dynamicConfigProvider.isRiskEnabled()).thenReturn(true);
        when(antiBotRiskService.isIpWhitelisted("10.0.0.8")).thenReturn(true);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/user/page");
        request.setRemoteAddr("10.0.0.8");
        request.addHeader("User-Agent", "curl/8.4.0");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);

        filter.doFilterInternal(request, response, (req, res) -> invoked.set(true));

        assertTrue(invoked.get());
        assertEquals(200, response.getStatus());
        verify(antiBotRiskService, never()).isBlocked(anyString());
        verify(antiBotRiskService, never()).matchBlockedUserAgent(anyString());
    }

    @Test
    @DisplayName("BULK_EXPORT：多次 POST 导出使用唯一成员累计计数，达阈值后正确记分")
    @SuppressWarnings("unchecked")
    void bulkExportUsesUniqueMembersAndTriggersAtThreshold() throws Exception {
        when(dynamicConfigProvider.isRiskEnabled()).thenReturn(true);
        when(dynamicConfigProvider.isRiskBehaviorEnabled()).thenReturn(true);
        when(dynamicConfigProvider.getRiskExportThreshold()).thenReturn(3);
        when(antiBotRiskService.isBlocked(anyString())).thenReturn(false);
        when(antiBotRiskService.matchBlockedUserAgent(any())).thenReturn(null);

        // 模拟真实 ZSET：成员去重，验证 filter 每次传不同成员而非固定常量 "export"
        Set<String> members = new HashSet<>();
        RScoredSortedSet<String> sortedSet = mock(RScoredSortedSet.class);
        when(redissonClient.<String>getScoredSortedSet(anyString())).thenReturn(sortedSet);
        doAnswer(inv -> {
            members.add(inv.getArgument(1));
            return true;
        }).when(sortedSet).add(anyDouble(), anyString());
        when(sortedSet.count(anyDouble(), anyBoolean(), anyDouble(), anyBoolean()))
                .thenAnswer(inv -> members.size());

        RBucket<Object> cooldownBucket = mock(RBucket.class);
        when(redissonClient.getBucket(anyString())).thenReturn(cooldownBucket);
        when(cooldownBucket.setIfAbsent(any(), any(Duration.class))).thenReturn(true);

        for (int i = 0; i < 3; i++) {
            MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/system/user/export");
            request.setRemoteAddr("2.3.4.5");
            request.addHeader("User-Agent", "Mozilla/5.0");
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilterInternal(request, response, (req, res) -> {});
        }

        assertEquals(3, members.size(), "每次导出应写入唯一成员，不能再被固定常量去重为 1");
        verify(antiBotRiskService).addRisk(any(RiskPrincipal.class), eq(30),
                eq("BULK_EXPORT"), eq("WARNING"), eq("/api/system/user/export"), eq("POST"), anyString(), anyString());
    }

    @Test
    @DisplayName("风控挑战：豁免 /auth/slider-verify 避免死锁；业务写接口需携带合法 risk 票据")
    @SuppressWarnings("unchecked")
    void challengeExemptsSliderVerifyAndAcceptsValidRiskTicket() throws Exception {
        when(dynamicConfigProvider.isRiskEnabled()).thenReturn(true);
        when(dynamicConfigProvider.isRiskChallengeEnabled()).thenReturn(true);
        when(antiBotRiskService.isBlocked(anyString())).thenReturn(false);
        when(antiBotRiskService.matchBlockedUserAgent(any())).thenReturn(null);
        when(antiBotRiskService.isChallengeRequired(any(RiskPrincipal.class))).thenReturn(true);

        // 1. 提交滑块校验自身必须豁免，否则永远死锁
        MockHttpServletRequest verifyReq = new MockHttpServletRequest("POST", "/api/auth/slider-verify");
        verifyReq.setRemoteAddr("3.3.3.3");
        verifyReq.addHeader("User-Agent", "Mozilla/5.0");
        MockHttpServletResponse verifyResp = new MockHttpServletResponse();
        AtomicBoolean verifyPassed = new AtomicBoolean(false);
        filter.doFilterInternal(verifyReq, verifyResp, (req, res) -> verifyPassed.set(true));
        assertTrue(verifyPassed.get(), "/api/auth/slider-verify 必须在挑战模式下豁免");

        // 2. 无票据调用业务写接口：返回 403 + X-Risk-Challenge: slide
        RBucket<Object> cooldownBucket = mock(RBucket.class);
        when(redissonClient.getBucket(anyString())).thenReturn(cooldownBucket);
        when(cooldownBucket.setIfAbsent(any(), any(Duration.class))).thenReturn(true);

        MockHttpServletRequest writeReq = new MockHttpServletRequest("POST", "/api/system/user");
        writeReq.setRemoteAddr("3.3.3.3");
        writeReq.addHeader("User-Agent", "Mozilla/5.0");
        MockHttpServletResponse writeResp = new MockHttpServletResponse();
        AtomicBoolean writePassed = new AtomicBoolean(false);
        filter.doFilterInternal(writeReq, writeResp, (req, res) -> writePassed.set(true));
        assertFalse(writePassed.get());
        assertEquals(403, writeResp.getStatus());
        assertEquals("slide", writeResp.getHeader("X-Risk-Challenge"));

        // 3. 携带合法 risk 场景票据重放：放行并标记通过挑战
        when(sliderChallengeVerifier.verifyAndConsume("ct_slider_ok", null, "risk", "3.3.3.3")).thenReturn(null);
        MockHttpServletRequest retryReq = new MockHttpServletRequest("POST", "/api/system/user");
        retryReq.setRemoteAddr("3.3.3.3");
        retryReq.addHeader("User-Agent", "Mozilla/5.0");
        retryReq.addHeader("X-Slider-Ticket", "ct_slider_ok");
        MockHttpServletResponse retryResp = new MockHttpServletResponse();
        AtomicBoolean retryPassed = new AtomicBoolean(false);
        filter.doFilterInternal(retryReq, retryResp, (req, res) -> retryPassed.set(true));
        assertTrue(retryPassed.get());
        verify(antiBotRiskService).markChallengePassed(any(RiskPrincipal.class));
    }

    @Test
    @DisplayName("PATH_SCAN：窗口内命中不同非静态 404 路径达阈值记 +35 分，静态图片 404 忽略")
    @SuppressWarnings("unchecked")
    void pathScanTriggersOnDistinct404AndIgnoresStaticAssets() throws Exception {
        when(dynamicConfigProvider.isRiskEnabled()).thenReturn(true);
        when(dynamicConfigProvider.isRiskBehaviorEnabled()).thenReturn(true);
        when(dynamicConfigProvider.getRiskPathScanThreshold()).thenReturn(2);
        when(antiBotRiskService.isBlocked(anyString())).thenReturn(false);
        when(antiBotRiskService.matchBlockedUserAgent(any())).thenReturn(null);

        Set<String> paths = new HashSet<>();
        RScoredSortedSet<String> sortedSet = mock(RScoredSortedSet.class);
        when(redissonClient.<String>getScoredSortedSet(anyString())).thenReturn(sortedSet);
        doAnswer(inv -> {
            paths.add(inv.getArgument(1));
            return true;
        }).when(sortedSet).add(anyDouble(), anyString());
        when(sortedSet.count(anyDouble(), anyBoolean(), anyDouble(), anyBoolean()))
                .thenAnswer(inv -> paths.size());

        RBucket<Object> cooldownBucket = mock(RBucket.class);
        when(redissonClient.getBucket(anyString())).thenReturn(cooldownBucket);
        when(cooldownBucket.setIfAbsent(any(), any(Duration.class))).thenReturn(true);

        // 静态资源 404 不应计入路径扫描
        MockHttpServletRequest imgReq = new MockHttpServletRequest("GET", "/assets/missing.png");
        imgReq.setRemoteAddr("4.4.4.4");
        imgReq.addHeader("User-Agent", "Mozilla/5.0");
        MockHttpServletResponse imgResp = new MockHttpServletResponse();
        filter.doFilterInternal(imgReq, imgResp, (req, res) -> ((MockHttpServletResponse) res).setStatus(404));
        assertTrue(paths.isEmpty());

        // 连续扫描两个不存在的敏感路径
        for (String uri : new String[]{"/api/admin/backup", "/api/debug/vars"}) {
            MockHttpServletRequest scanReq = new MockHttpServletRequest("GET", uri);
            scanReq.setRemoteAddr("4.4.4.4");
            scanReq.addHeader("User-Agent", "Mozilla/5.0");
            MockHttpServletResponse scanResp = new MockHttpServletResponse();
            filter.doFilterInternal(scanReq, scanResp, (req, res) -> ((MockHttpServletResponse) res).setStatus(404));
        }

        verify(antiBotRiskService).addRisk(any(RiskPrincipal.class), eq(35),
                eq("PATH_SCAN"), eq("WARNING"), eq("/api/debug/vars"), eq("GET"), anyString(), anyString());
    }

    @Test
    @DisplayName("蜜罐开关关闭时，扫描 /api/system/internal/* 仍执行爬虫 UA 拦截")
    void honeypotPathNotExemptWhenHoneypotDisabled() throws Exception {
        when(dynamicConfigProvider.isRiskEnabled()).thenReturn(true);
        when(dynamicConfigProvider.isHoneypotEnabled()).thenReturn(false);
        when(antiBotRiskService.isBlocked(anyString())).thenReturn(false);
        when(antiBotRiskService.matchBlockedUserAgent("nuclei/3.1")).thenReturn("nuclei");

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/internal/db-backup");
        request.setRemoteAddr("6.6.6.6");
        request.addHeader("User-Agent", "nuclei/3.1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean invoked = new AtomicBoolean(false);

        filter.doFilterInternal(request, response, (req, res) -> invoked.set(true));

        assertEquals(403, response.getStatus());
        assertFalse(invoked.get());
        verify(antiBotRiskService).addRisk(any(RiskPrincipal.class), eq(40), eq("UA_BLOCK"), eq("BLOCKED"),
                anyString(), eq("GET"), anyString(), anyString());
    }

    @Test
    @DisplayName("GET 敏感导出接口触发风控挑战，且同主体并发请求共享短期已验票据不再竞态 403")
    @SuppressWarnings("unchecked")
    void getExportRequiresChallengeAndAllowsConcurrentReplayTicket() throws Exception {
        when(dynamicConfigProvider.isRiskEnabled()).thenReturn(true);
        when(dynamicConfigProvider.isRiskChallengeEnabled()).thenReturn(true);
        when(antiBotRiskService.isBlocked(anyString())).thenReturn(false);
        when(antiBotRiskService.matchBlockedUserAgent(any())).thenReturn(null);
        when(antiBotRiskService.isChallengeRequired(any(RiskPrincipal.class))).thenReturn(true);

        RBucket<Object> cooldownBucket = mock(RBucket.class);
        when(redissonClient.getBucket(contains("security:risk:cd:"))).thenReturn(cooldownBucket);
        when(cooldownBucket.setIfAbsent(any(), any(Duration.class))).thenReturn(true);

        // 1. 无票据 GET /export 触发滑块挑战
        MockHttpServletRequest getExportReq = new MockHttpServletRequest("GET", "/api/system/user/export");
        getExportReq.setRemoteAddr("7.7.7.7");
        getExportReq.addHeader("User-Agent", "Mozilla/5.0");
        MockHttpServletResponse challengeResp = new MockHttpServletResponse();
        filter.doFilterInternal(getExportReq, challengeResp, (req, res) -> {});
        assertEquals(403, challengeResp.getStatus());
        assertEquals("slide", challengeResp.getHeader("X-Risk-Challenge"));

        // 2. 第一个并发请求消费成功并写入短期重放窗，第二个带同一 ticket 竞态请求也平稳放行
        RBucket<String> ticketWindowBucket = mock(RBucket.class);
        when(redissonClient.<String>getBucket(contains("security:risk:ticket-ok:"))).thenReturn(ticketWindowBucket);
        when(ticketWindowBucket.get()).thenReturn(null, "ct_slider_batch");
        when(sliderChallengeVerifier.verifyAndConsume("ct_slider_batch", null, "risk", "7.7.7.7")).thenReturn(null);

        MockHttpServletRequest r1 = new MockHttpServletRequest("POST", "/api/system/user");
        r1.setRemoteAddr("7.7.7.7");
        r1.addHeader("User-Agent", "Mozilla/5.0");
        r1.addHeader("X-Slider-Ticket", "ct_slider_batch");
        AtomicBoolean pass1 = new AtomicBoolean(false);
        filter.doFilterInternal(r1, new MockHttpServletResponse(), (req, res) -> pass1.set(true));
        assertTrue(pass1.get());

        MockHttpServletRequest r2 = new MockHttpServletRequest("POST", "/api/system/user");
        r2.setRemoteAddr("7.7.7.7");
        r2.addHeader("User-Agent", "Mozilla/5.0");
        r2.addHeader("X-Slider-Ticket", "ct_slider_batch");
        AtomicBoolean pass2 = new AtomicBoolean(false);
        filter.doFilterInternal(r2, new MockHttpServletResponse(), (req, res) -> pass2.set(true));
        assertTrue(pass2.get(), "同主体并发写请求复用同一刚通过的 ticket 时应平滑放行");
    }
}
