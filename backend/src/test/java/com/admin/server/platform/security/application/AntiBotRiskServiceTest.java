package com.admin.server.platform.security.application;

import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.platform.security.api.RiskSubjectVO;
import com.admin.server.platform.security.infrastructure.persistence.po.SecurityEventDO;
import com.admin.server.platform.config.api.SecurityConfigPort;
import com.admin.server.platform.security.application.impl.AntiBotRiskServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RBucket;
import org.redisson.api.RKeys;
import org.redisson.api.RScript;
import org.redisson.api.RedissonClient;
import org.redisson.api.options.KeysScanOptions;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("行为风控服务单元测试")
class AntiBotRiskServiceTest {

    @Mock
    private RedissonClient redissonClient;

    @Mock
    private RScript script;

    @Mock
    private RBucket<Object> bucket;

    @Mock
    private RBucket<Object> blockedBucket;

    @Mock
    private RBucket<Object> clearBucket;

    @Mock
    private SecurityEventService securityEventService;

    @Mock
    private SecurityConfigPort securityConfigPort;

    @Mock
    private RiskAlertNotifier riskAlertNotifier;

    @InjectMocks
    private AntiBotRiskServiceImpl antiBotRiskService;

    @Test
    @DisplayName("matchBlockedUserAgent：准确识别自动化爬虫与扫描器 UA")
    void testMatchBlockedUserAgent() {
        assertNotNull(antiBotRiskService.matchBlockedUserAgent("python-requests/2.31.0"));
        assertNotNull(antiBotRiskService.matchBlockedUserAgent("curl/8.1.2"));
        assertNotNull(antiBotRiskService.matchBlockedUserAgent("Scrapy/2.11.0 (+https://scrapy.org)"));
        assertNotNull(antiBotRiskService.matchBlockedUserAgent("Mozilla/5.0 (compatible; Go-http-client/1.1)"));
        assertNotNull(antiBotRiskService.matchBlockedUserAgent("HeadlessChrome/118.0.5993.88"));
        assertNotNull(antiBotRiskService.matchBlockedUserAgent("sqlmap/1.7.2"));
        assertNotNull(antiBotRiskService.matchBlockedUserAgent("Nikto/2.5.0"));

        // 正常浏览器 User-Agent 不应误报
        assertNull(antiBotRiskService.matchBlockedUserAgent(
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36"));
        assertNull(antiBotRiskService.matchBlockedUserAgent(null));
        assertNull(antiBotRiskService.matchBlockedUserAgent(""));
    }

    @Test
    @DisplayName("RiskLevel：按阈值映射五个处置等级")
    void testRiskLevelMapping() {
        assertEquals(RiskLevel.NORMAL, RiskLevel.of(0, 30, 50, 70, 90));
        assertEquals(RiskLevel.NOTICE, RiskLevel.of(30, 30, 50, 70, 90));
        assertEquals(RiskLevel.WARNING, RiskLevel.of(50, 30, 50, 70, 90));
        assertEquals(RiskLevel.CHALLENGE, RiskLevel.of(70, 30, 50, 70, 90));
        assertEquals(RiskLevel.BLOCK, RiskLevel.of(90, 30, 50, 70, 90));

        // 六档重载：临时封禁与最高档封禁必须能区分
        assertEquals(RiskLevel.BLOCK, RiskLevel.of(90, 30, 50, 70, 90, 120));
        assertEquals(RiskLevel.BAN, RiskLevel.of(120, 30, 50, 70, 90, 120));
        assertEquals(5, RiskLevel.BAN.getCode());
    }

    @Test
    @DisplayName("RiskPrincipal：裸 IP 与带前缀标识都能归一化为同一主体")
    void testPrincipalNormalize() {
        assertEquals("ip:1.2.3.4", RiskPrincipal.normalize("1.2.3.4", "1.2.3.4").key());
        assertEquals("ip:1.2.3.4", RiskPrincipal.normalize("ip:1.2.3.4", null).key());
        assertEquals("user:12", RiskPrincipal.normalize("user:12", "1.2.3.4").key());
        assertEquals("user:12", RiskPrincipal.ofUser(12L, "1.2.3.4").key());
        assertEquals("user", RiskPrincipal.ofUser(12L, null).type());
        assertEquals("ip:unknown", RiskPrincipal.normalize("", "").key());
    }

    /** 统一桩：风控开启 + 默认阈值 + Lua 汇总脚本返回指定总分 */
    private void stubRisk(long totalScore) {
        stubRiskWith(List.of(totalScore, 1L, System.currentTimeMillis()));
    }

    /** 同上，但可自定义 Lua 返回值（用于验证字符串返回值） */
    private void stubRiskWith(List<Object> scriptResult) {
        when(securityConfigPort.isRiskEnabled()).thenReturn(true);
        when(securityConfigPort.getRiskWindowMinutes()).thenReturn(60);
        when(securityConfigPort.getRiskNoticeScore()).thenReturn(30);
        when(securityConfigPort.getRiskWarnScore()).thenReturn(50);
        when(securityConfigPort.getRiskChallengeScore()).thenReturn(70);
        when(securityConfigPort.getRiskBlockScore()).thenReturn(90);
        when(securityConfigPort.getRiskBanScore()).thenReturn(120);
        lenient().when(securityConfigPort.getRiskBlockSeconds()).thenReturn(3600L);
        doReturn(script).when(redissonClient).getScript(any(org.redisson.client.codec.Codec.class));
        doReturn(scriptResult).when(script)
                .eval(any(RScript.Mode.class), anyString(), any(RScript.ReturnType.class), anyList(),
                        any(), any(), any(), any(), any());
        lenient().doReturn(bucket).when(redissonClient).getBucket(anyString());
    }

    @Test
    @DisplayName("addRisk：累加窗口分，达到临时封禁阈值时写入封禁标记，且分桶脚本只调用一次")
    void testAddRiskAutoBlock() {
        stubRisk(95);

        int total = antiBotRiskService.addRisk("1.2.3.4", "1.2.3.4", 40,
                "UA_BLOCK", "BLOCKED", "/api/test", "GET", "python-requests/2.28", "命中UA");

        assertEquals(95, total);
        verify(script, times(1)).eval(any(RScript.Mode.class), anyString(), any(RScript.ReturnType.class),
                anyList(), any(), any(), any(), any(), any());
        verify(bucket).set(any(), any(java.time.Duration.class));
        verify(securityEventService).recordAsync(any(SecurityEventDO.class));
    }

    @Test
    @DisplayName("addRisk：风控总开关关闭时不记分，也不触达 Redis 写入")
    void testAddRiskDisabled() {
        when(securityConfigPort.isRiskEnabled()).thenReturn(false);
        doReturn(script).when(redissonClient).getScript(any(org.redisson.client.codec.Codec.class));
        doReturn(List.of(0L, 0L, 0L)).when(script)
                .eval(any(RScript.Mode.class), anyString(), any(RScript.ReturnType.class), anyList(),
                        any(), any(), any(), any(), any());

        antiBotRiskService.addRisk("1.2.3.4", "1.2.3.4", 40,
                "UA_BLOCK", "BLOCKED", "/api/test", "GET", "ua", "reason");

        verify(securityEventService, never()).recordAsync(any(SecurityEventDO.class));
        verify(riskAlertNotifier, never()).notify(any(), any(), any(), anyInt(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("告警去重：同一主体同一事件同一等级在去重期内只推送一次")
    void testAlertDeduplicated() {
        stubRisk(95);
        // 第一次拿到去重许可，之后都被拒绝
        when(bucket.setIfAbsent(any(), any(java.time.Duration.class))).thenReturn(true, false, false);

        for (int i = 0; i < 3; i++) {
            antiBotRiskService.addRisk("1.2.3.4", "1.2.3.4", 15,
                    "SIGN_FAIL", "BLOCKED", "/api/test", "POST", "ua", "签名不匹配");
        }

        verify(riskAlertNotifier, times(1)).notify(eq("SIGN_FAIL"), eq("ip:1.2.3.4"), eq("临时封禁"),
                eq(95), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("blockPrincipal：已有封禁剩余时长更长时不被较短的写入覆盖")
    void testBlockNeverShortens() {
        doReturn(bucket).when(redissonClient).getBucket(anyString());
        // 剩余 7 天，新请求只有 1 天
        when(bucket.remainTimeToLive()).thenReturn(7 * 86400_000L);

        antiBotRiskService.blockPrincipal("1.2.3.4", 86400L, "蜜罐");

        verify(bucket, never()).set(any(), any(java.time.Duration.class));
    }

    @Test
    @DisplayName("blockPrincipal：永久封禁不被覆盖；剩余更短或不存在时正常写入")
    void testBlockExtendsWhenShorter() {
        doReturn(bucket).when(redissonClient).getBucket(anyString());
        when(bucket.remainTimeToLive()).thenReturn(-1L, 600_000L, -2L);

        antiBotRiskService.blockPrincipal("1.2.3.4", 86400L, "a");
        antiBotRiskService.blockPrincipal("1.2.3.4", 86400L, "b");
        antiBotRiskService.blockPrincipal("1.2.3.4", 86400L, "c");

        // 第一次永久封禁不动，后两次（剩余 10 分钟、不存在）写入
        verify(bucket, times(2)).set(any(), any(java.time.Duration.class));
    }

    @Test
    @DisplayName("Lua 返回值为字符串时同样能正确取分，不会静默变成 0")
    void testScriptStringResultStillCounted() {
        stubRiskWith(List.of("95", "1", "123"));

        int total = antiBotRiskService.addRisk("1.2.3.4", "1.2.3.4", 40,
                "UA_BLOCK", "BLOCKED", "/api/test", "GET", "ua", "reason");

        assertEquals(95, total);
    }
    @Test
    @DisplayName("总开关关闭后，历史风险分不再触发挑战")
    void testChallengeNotRequiredWhenRiskDisabled() {
        when(securityConfigPort.isRiskEnabled()).thenReturn(false);

        assertFalse(antiBotRiskService.isChallengeRequired(RiskPrincipal.ofIp("1.2.3.4")));
    }
    @Test
    @DisplayName("isBlocked：命中封禁标记返回 true，空 IP 返回 false")
    void testIsBlocked() {
        when(redissonClient.getBucket("security:risk:block:ip:1.2.3.4")).thenReturn(blockedBucket);
        when(redissonClient.getBucket("security:risk:block:ip:5.6.7.8")).thenReturn(clearBucket);
        when(redissonClient.getBucket("security:risk:block:5.6.7.8")).thenReturn(clearBucket);
        when(blockedBucket.isExists()).thenReturn(true);
        when(clearBucket.isExists()).thenReturn(false);

        assertTrue(antiBotRiskService.isBlocked("1.2.3.4"));
        assertFalse(antiBotRiskService.isBlocked("5.6.7.8"));
    }

    @Test
    @DisplayName("幽灵封禁修复：窗口分已过期为 0 但仍在封禁期的主体必须出现在风险列表")
    void testGhostBlockAppearsInActiveRiskList() {
        when(securityConfigPort.getRiskWindowMinutes()).thenReturn(60);
        when(securityConfigPort.getRiskNoticeScore()).thenReturn(30);
        when(securityConfigPort.getRiskWarnScore()).thenReturn(50);
        when(securityConfigPort.getRiskChallengeScore()).thenReturn(70);
        when(securityConfigPort.getRiskBlockScore()).thenReturn(90);
        when(securityConfigPort.getRiskBanScore()).thenReturn(120);

        RKeys rkeys = mock(RKeys.class);
        when(redissonClient.getKeys()).thenReturn(rkeys);
        // 新索引优化版本优先扫描封禁键（返回手动拉黑 IP），再扫描窗口键（返回空）
        when(rkeys.getKeys(any(KeysScanOptions.class)))
                .thenReturn(List.of("security:risk:block:ip:9.9.9.9"), List.of());
        doReturn(script).when(redissonClient).getScript(any(org.redisson.client.codec.Codec.class));
        doReturn(List.of(0L, 0L, 0L)).when(script)
                .eval(any(RScript.Mode.class), anyString(), any(RScript.ReturnType.class), anyList(),
                        any(), any(), any(), any(), any());

        when(redissonClient.getBucket("security:risk:block:ip:9.9.9.9")).thenReturn(blockedBucket);
        when(blockedBucket.isExists()).thenReturn(true);
        when(blockedBucket.get()).thenReturn("管理员手动封禁");
        when(blockedBucket.remainTimeToLive()).thenReturn(3_600_000L);

        List<RiskSubjectVO> activeList = antiBotRiskService.getActiveRiskList();

        assertEquals(1, activeList.size());
        assertEquals("ip:9.9.9.9", activeList.get(0).getPrincipal());
        assertTrue(Boolean.TRUE.equals(activeList.get(0).getBlocked()));
        assertEquals(0, activeList.get(0).getRiskScore());
        assertEquals("管理员手动封禁", activeList.get(0).getReason());
    }

    @Test
    @DisplayName("审计字段安全截断：超长 URI/原因/UA 落库前按表列宽截断，避免数据库报错")
    void testPersistEventTruncatesOversizedColumns() {
        stubRisk(40);
        String longUri = "/api/" + "a".repeat(400);
        String longReason = "原因" + "x".repeat(400);
        String longUa = "Mozilla/" + "u".repeat(600);

        antiBotRiskService.addRisk("1.2.3.4", "1.2.3.4", 40,
                "UA_BLOCK", "BLOCKED", longUri, "GET", longUa, longReason);

        ArgumentCaptor<SecurityEventDO> captor = ArgumentCaptor.forClass(SecurityEventDO.class);
        verify(securityEventService).recordAsync(captor.capture());
        SecurityEventDO saved = captor.getValue();
        assertTrue(saved.getRequestUri().length() <= 255);
        assertTrue(saved.getReason().length() <= 255);
        assertTrue(saved.getUserAgent().length() <= 500);
    }

    @Test
    @DisplayName("WARNING 档位按配置推送告警，且原始 BLOCKED 在挑战档不被误改写为 CHALLENGE")
    void testWarningAlertSentAndBlockedActionPreservedInChallengeLevel() {
        // 55 分 -> WARNING 档，应推送告警
        stubRisk(55);
        when(bucket.setIfAbsent(any(), any(java.time.Duration.class))).thenReturn(true);

        antiBotRiskService.addRisk("2.2.2.2", "2.2.2.2", 20,
                "PATH_SCAN", "WARNING", "/api/scan", "GET", "ua", "目录扫描");

        verify(riskAlertNotifier).notify(eq("PATH_SCAN"), eq("ip:2.2.2.2"), eq("警告"),
                eq(55), eq("WARNING"), anyString(), anyString(), anyString());

        // 75 分 -> CHALLENGE 档，原始 BLOCKED 不应被篡改为 CHALLENGE
        stubRisk(75);
        antiBotRiskService.addRisk("2.2.2.2", "2.2.2.2", 20,
                "UA_BLOCK", "BLOCKED", "/api/test", "GET", "sqlmap", "扫描器");

        ArgumentCaptor<SecurityEventDO> captor = ArgumentCaptor.forClass(SecurityEventDO.class);
        verify(securityEventService, times(2)).recordAsync(captor.capture());
        SecurityEventDO second = captor.getAllValues().get(1);
        assertEquals("BLOCKED", second.getAction());
    }

    @Test
    @DisplayName("IP 白名单支持单 IP 与 CIDR 网段；自定义 UA 与新增扫描器库均命中")
    void testWhitelistAndCustomUa() {
        when(securityConfigPort.getRiskIpWhitelist()).thenReturn("10.0.0.0/8, 203.0.113.5");
        assertTrue(antiBotRiskService.isIpWhitelisted("10.12.34.56"));
        assertTrue(antiBotRiskService.isIpWhitelisted("203.0.113.5"));
        assertFalse(antiBotRiskService.isIpWhitelisted("198.51.100.1"));

        // 新增内置扫描器
        assertNotNull(antiBotRiskService.matchBlockedUserAgent("Nuclei - Open-source project"));
        assertNotNull(antiBotRiskService.matchBlockedUserAgent("xray/1.9.11"));
        // 动态自定义关键字
        when(securityConfigPort.getRiskCustomUaKeywords()).thenReturn("internal-crawler, bad-agent");
        assertEquals("bad-agent", antiBotRiskService.matchBlockedUserAgent("CustomClient/1.0 (Bad-Agent)"));
    }

    @Test
    @DisplayName("登录主体记分联动来源 IP：IP 累加达到封禁阈值时自动封禁 IP")
    void testUserRiskLinksToIpAndBlocksIpAtThreshold() {
        when(securityConfigPort.isRiskEnabled()).thenReturn(true);
        when(securityConfigPort.getRiskWindowMinutes()).thenReturn(60);
        when(securityConfigPort.getRiskNoticeScore()).thenReturn(30);
        when(securityConfigPort.getRiskWarnScore()).thenReturn(50);
        when(securityConfigPort.getRiskChallengeScore()).thenReturn(70);
        when(securityConfigPort.getRiskBlockScore()).thenReturn(90);
        when(securityConfigPort.getRiskBanScore()).thenReturn(120);
        when(securityConfigPort.getRiskBlockSeconds()).thenReturn(3600L);
        when(securityConfigPort.getRiskIpWhitelist()).thenReturn("");

        doReturn(script).when(redissonClient).getScript(any(org.redisson.client.codec.Codec.class));
        // 第一次 evalWindow 是 user:7（40分，未达封禁），第二次 evalWindow 是 ip:8.8.8.8（95分，达到封禁）
        doReturn(List.of(40L, 1L, System.currentTimeMillis()), List.of(95L, 4L, System.currentTimeMillis()))
                .when(script)
                .eval(any(RScript.Mode.class), anyString(), any(RScript.ReturnType.class), anyList(),
                        any(), any(), any(), any(), any());
        doReturn(bucket).when(redissonClient).getBucket(anyString());
        when(bucket.remainTimeToLive()).thenReturn(-2L);
        when(bucket.setIfAbsent(any(), any(java.time.Duration.class))).thenReturn(true);

        antiBotRiskService.addRisk(RiskPrincipal.ofUser(7L, "8.8.8.8"), 30,
                "AUTHZ_PROBE", "BLOCKED", "/api/system/user", "POST", "Mozilla/5.0", "越权探测");

        // 验证 ip:8.8.8.8 被封禁并记录了 RISK_BLOCK 联动事件
        verify(redissonClient, atLeastOnce()).getBucket("security:risk:block:ip:8.8.8.8");
        verify(bucket).set(contains("同 IP 多账号"), any(java.time.Duration.class));
        ArgumentCaptor<SecurityEventDO> captor = ArgumentCaptor.forClass(SecurityEventDO.class);
        verify(securityEventService, times(2)).recordAsync(captor.capture());
        assertTrue(captor.getAllValues().stream().anyMatch(e -> "RISK_BLOCK".equals(e.getEventType())
                && "ip:8.8.8.8".equals(e.getPrincipal())));
        // 联动 IP 自动封禁必须同步推送告警，不得漏报
        verify(riskAlertNotifier).notify(eq("RISK_BLOCK"), eq("ip:8.8.8.8"), anyString(),
                eq(95), eq("FORBIDDEN"), anyString(), anyString(), eq("8.8.8.8"));
    }

    @Test
    @DisplayName("账号封禁强制下线时同步吊销全量会话密钥并断开 WebSocket 长连接")
    @SuppressWarnings("unchecked")
    void testForceLogoutRevokesKeysAndClosesWs() {
        var keyManager = mock(com.admin.server.framework.security.core.service.SessionKeyManager.class);
        var wsHandler = mock(com.admin.server.framework.websocket.MessageWebSocketHandler.class);
        var keyProvider = mock(org.springframework.beans.factory.ObjectProvider.class);
        var wsProvider = mock(org.springframework.beans.factory.ObjectProvider.class);
        when(keyProvider.getIfAvailable()).thenReturn(keyManager);
        when(wsProvider.getIfAvailable()).thenReturn(wsHandler);

        AntiBotRiskServiceImpl wiredService = new AntiBotRiskServiceImpl(
                redissonClient, securityEventService, securityConfigPort, riskAlertNotifier, null,
                keyProvider, wsProvider);

        doReturn(bucket).when(redissonClient).getBucket("security:risk:block:user:55");
        when(bucket.remainTimeToLive()).thenReturn(-2L);

        wiredService.blockPrincipal("user:55", 3600L, "异常行为");

        verify(keyManager).revokeAllByUser(55L);
        verify(wsHandler).closeUserSessions(eq(55L), anyString());
    }

    @Test
    @DisplayName("recordManualAudit：操作账号主体时不把管理员 IP 误写入事件的 ipaddr 列")
    void testManualAuditOnUserDoesNotPolluteIpColumn() {
        doReturn(script).when(redissonClient).getScript(any(org.redisson.client.codec.Codec.class));
        doReturn(List.of(20L, 1L, 0L)).when(script)
                .eval(any(RScript.Mode.class), anyString(), any(RScript.ReturnType.class), anyList(),
                        any(), any(), any(), any(), any());

        antiBotRiskService.recordManualAudit("user:12", "198.51.100.99", "MANUAL_BLOCK", "FORBIDDEN",
                "/api/system/security/block", "Mozilla/5.0", "恶意刷接口");

        ArgumentCaptor<SecurityEventDO> captor = ArgumentCaptor.forClass(SecurityEventDO.class);
        verify(securityEventService).recordAsync(captor.capture());
        SecurityEventDO saved = captor.getValue();
        assertEquals("user:12", saved.getPrincipal());
        assertEquals("-", saved.getIpaddr());
        assertTrue(saved.getReason().contains("198.51.100.99"));
    }
}
