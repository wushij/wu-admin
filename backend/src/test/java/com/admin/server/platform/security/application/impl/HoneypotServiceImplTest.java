package com.admin.server.platform.security.application.impl;

import cn.hutool.json.JSONUtil;
import com.admin.server.framework.security.core.HoneypotPaths;
import com.admin.server.platform.config.api.SecurityConfigPort;
import com.admin.server.platform.security.application.AntiBotRiskService;
import com.admin.server.platform.security.application.HoneypotResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("蜜罐诱捕服务单元测试")
class HoneypotServiceImplTest {

    @Mock
    private AntiBotRiskService antiBotRiskService;

    @Mock
    private SecurityConfigPort securityConfigPort;

    @InjectMocks
    private HoneypotServiceImpl honeypotService;

    @Test
    @DisplayName("isEnabled：读取系统配置开关")
    void testIsEnabled() {
        when(securityConfigPort.isHoneypotEnabled()).thenReturn(true);
        assertTrue(honeypotService.isEnabled());

        when(securityConfigPort.isHoneypotEnabled()).thenReturn(false);
        assertFalse(honeypotService.isEnabled());
    }

    @Test
    @DisplayName("hit：命中后按 IP 加分并封禁，响应体是诱饵数据")
    void testHitRecordsRiskAndReturnsDecoy() {
        when(securityConfigPort.isRiskEnabled()).thenReturn(true);
        when(securityConfigPort.getHoneypotRiskDelta()).thenReturn(80);
        when(securityConfigPort.getHoneypotBlockSeconds()).thenReturn(86400L);
        when(securityConfigPort.getHoneypotTarpitMs()).thenReturn(0);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/system/internal/db-backup");
        request.setMethod("GET");
        request.setRemoteAddr("1.2.3.4");
        request.addHeader("User-Agent", "curl/8.0");

        HoneypotResult result = honeypotService.hit(request, "db-backup");

        // 记分与封禁都必须落在真实 IP 上，换成设备标识会被伪造绕过
        verify(antiBotRiskService).addRisk(eq("1.2.3.4"), eq("1.2.3.4"), eq(80),
                eq("HONEYPOT"), eq("FORBIDDEN"), contains("/system/internal/db-backup"),
                eq("GET"), anyString(), contains("trap=db-backup"));
        verify(antiBotRiskService).blockPrincipal(eq("1.2.3.4"), eq(86400L), anyString());

        assertEquals(200, result.getHttpStatus());
        String body = JSONUtil.toJsonStr(result.getBody());
        assertTrue(body.contains("export_id"), "诱饵响应应带 export_id，伪装成真实导出接口");
        assertTrue(body.contains("sys_user"), "db-backup 诱饵应伪装成数据库导出");
        // canary 用于追溯泄露来源，格式为 hk + 10 位十六进制
        assertTrue(body.matches("(?s).*\\bhk[0-9a-f]{10}\\b.*"), "诱饵必须嵌入 canary 标识");
    }

    @Test
    @DisplayName("hit：风控总开关关闭时不写封禁标记，避免应急关闭后仍产生新封禁")
    void testHitDoesNotBlockWhenRiskDisabled() {
        when(securityConfigPort.isRiskEnabled()).thenReturn(false);
        when(securityConfigPort.getHoneypotRiskDelta()).thenReturn(80);
        when(securityConfigPort.getHoneypotTarpitMs()).thenReturn(0);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/system/internal/db-backup");
        request.setMethod("GET");
        request.setRemoteAddr("1.2.3.4");
        request.addHeader("User-Agent", "curl/8.0");

        HoneypotResult result = honeypotService.hit(request, "db-backup");

        verify(antiBotRiskService, never()).blockPrincipal(anyString(), anyLong(), anyString());
        assertEquals(200, result.getHttpStatus());
    }

    @Test
    @DisplayName("hit：延迟并发受信号量限制，许可耗尽时不再占用线程 sleep")
    void testTarpitSkippedWhenPermitsExhausted() throws Exception {
        when(securityConfigPort.isRiskEnabled()).thenReturn(true);
        when(securityConfigPort.getHoneypotRiskDelta()).thenReturn(80);
        when(securityConfigPort.getHoneypotBlockSeconds()).thenReturn(86400L);
        when(securityConfigPort.getHoneypotTarpitMs()).thenReturn(3000);

        // 把许可全部占满，模拟扫描器高并发
        java.util.concurrent.Semaphore permits = (java.util.concurrent.Semaphore)
                org.springframework.test.util.ReflectionTestUtils.getField(honeypotService, "tarpitPermits");
        permits.acquire(permits.availablePermits());

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/system/internal/db-backup");
        request.setMethod("GET");
        request.setRemoteAddr("1.2.3.4");

        long start = System.nanoTime();
        honeypotService.hit(request, "db-backup");
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertTrue(elapsedMs < 1000, "许可耗尽时必须直接返回，实际耗时 " + elapsedMs + "ms");
    }

    @Test
    @DisplayName("resolveTrapId 与 matches：覆盖内部前缀与全网高频高危漏扫路径")
    void testResolveTrapId() {
        assertEquals("db-backup", HoneypotPaths.resolveTrapId("/api/system/internal/db-backup"));
        assertEquals("config-export", HoneypotPaths.resolveTrapId("/system/internal/config-export"));
        assertEquals("console", HoneypotPaths.resolveTrapId("/api/system/internal/console/debug/exec"));
        assertEquals("unknown", HoneypotPaths.resolveTrapId("/api/system/internal"));
        assertEquals("unknown", HoneypotPaths.resolveTrapId(null));

        assertTrue(HoneypotPaths.matches("/api/.env"));
        assertTrue(HoneypotPaths.matches("/.env.prod"));
        assertTrue(HoneypotPaths.matches("/api/.git/config"));
        assertTrue(HoneypotPaths.matches("/api/.git/HEAD"));
        assertTrue(HoneypotPaths.matches("/.git/head"));
        assertTrue(HoneypotPaths.matches("/api/backup.sql"));
        assertTrue(HoneypotPaths.matches("/api/druid/index.html"));
        assertTrue(HoneypotPaths.matches("/api/phpMyAdmin/index.php"));
        assertTrue(HoneypotPaths.matches("/api/wp-login.php"));
        assertFalse(HoneypotPaths.matches("/api/system/user/page"));

        assertEquals("dotenv", HoneypotPaths.resolveTrapId("/api/.env"));
        assertEquals("dotenv", HoneypotPaths.resolveTrapId("/.env.production"));
        assertEquals("git-config", HoneypotPaths.resolveTrapId("/api/.git/config"));
        assertEquals("git-config", HoneypotPaths.resolveTrapId("/.git/HEAD"));
        assertEquals("git-config", HoneypotPaths.resolveTrapId("/.git/head"));
        assertEquals("backup-sql", HoneypotPaths.resolveTrapId("/api/backup.sql"));
        assertEquals("druid", HoneypotPaths.resolveTrapId("/api/druid/index.html"));
        assertEquals("phpmyadmin", HoneypotPaths.resolveTrapId("/api/phpMyAdmin/index.php"));
        assertEquals("wp-login", HoneypotPaths.resolveTrapId("/api/wp-login.php"));
    }

    @Test
    @DisplayName("诱饵内容真实度：user-dump 密码含标准 $2a$10$ BCrypt 前缀，db-backup 时间动态生成，高危路径返回对应格式")
    void testDecoyRealismAndHighRiskTraps() {
        when(securityConfigPort.getHoneypotTarpitMs()).thenReturn(0);

        // 1. user-dump：检查标准 60 位 BCrypt 哈希
        MockHttpServletRequest userReq = new MockHttpServletRequest("GET", "/api/system/internal/user-dump");
        userReq.setRemoteAddr("127.0.0.1");
        String userJson = JSONUtil.toJsonStr(honeypotService.hit(userReq, "user-dump").getBody());
        assertTrue(userJson.matches("(?s).*\\$2a\\$10\\$[A-Za-z0-9./]{53}.*"),
                "user-dump 假密码必须为标准 60 字符 $2a$10$ BCrypt 格式");

        // 2. db-backup：generated_at 动态生成，不再硬编码 2026-10-27
        MockHttpServletRequest dbReq = new MockHttpServletRequest("GET", "/api/system/internal/db-backup");
        dbReq.setRemoteAddr("127.0.0.1");
        String dbJson = JSONUtil.toJsonStr(honeypotService.hit(dbReq, "db-backup").getBody());
        assertFalse(dbJson.contains("2026-10-27 03:12:44"), "generated_at 不应再硬编码历史日期");

        // 3. config-export：随机密码不再局限在 Aa1!@# 6 字符窄池内
        MockHttpServletRequest cfgReq = new MockHttpServletRequest("GET", "/api/system/internal/config-export");
        cfgReq.setRemoteAddr("127.0.0.1");
        String cfgJson = JSONUtil.toJsonStr(honeypotService.hit(cfgReq, "config-export").getBody());
        String dbPassword = JSONUtil.parseObj(cfgJson).getJSONObject("data").getStr("spring.datasource.password");
        assertEquals(18, dbPassword.length());
        assertFalse(dbPassword.matches("[Aa1!@#]+"), "随机密码必须使用完整字符集，避免 6 字符窄池穿帮");

        // 4. /.env 与 /.git/config 返回对应纯文本与 canary
        MockHttpServletRequest envReq = new MockHttpServletRequest("GET", "/api/.env");
        envReq.setRemoteAddr("127.0.0.1");
        HoneypotResult envRes = honeypotService.hit(envReq, "dotenv");
        assertEquals("text/plain;charset=UTF-8", envRes.getContentType());
        assertTrue(String.valueOf(envRes.getBody()).contains("DB_HOST=10.255.255.17"));
        assertTrue(String.valueOf(envRes.getBody()).matches("(?s).*\\bhk[0-9a-f]{10}\\b.*"));

        MockHttpServletRequest gitReq = new MockHttpServletRequest("GET", "/api/.git/config");
        gitReq.setRemoteAddr("127.0.0.1");
        HoneypotResult gitRes = honeypotService.hit(gitReq, "git-config");
        assertEquals("text/plain;charset=UTF-8", gitRes.getContentType());
        assertTrue(String.valueOf(gitRes.getBody()).contains("[remote \"origin\"]"));
    }

    @Test
    @DisplayName("已登录账号踩蜜罐时，同步对 user:<uid> 记录 HONEYPOT 关联安全事件并封禁账号")
    void testLoggedInUserRecordsUserEventAndBlocksUser() {
        when(securityConfigPort.isRiskEnabled()).thenReturn(true);
        when(securityConfigPort.getHoneypotRiskDelta()).thenReturn(80);
        when(securityConfigPort.getHoneypotBlockSeconds()).thenReturn(86400L);
        when(securityConfigPort.getHoneypotTarpitMs()).thenReturn(0);
        when(antiBotRiskService.isIpWhitelisted("203.0.113.9")).thenReturn(false);

        HoneypotServiceImpl loggedInService = new HoneypotServiceImpl(antiBotRiskService, securityConfigPort) {
            @Override
            Long resolveLoginUserId() {
                return 42L;
            }
        };

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/.env");
        request.setRemoteAddr("203.0.113.9");
        request.addHeader("User-Agent", "Mozilla/5.0");

        loggedInService.hit(request, "dotenv");

        // IP 维度与账号维度均须落 HONEYPOT 安全事件并执行封禁
        verify(antiBotRiskService).addRisk(eq("203.0.113.9"), eq("203.0.113.9"), eq(80),
                eq("HONEYPOT"), eq("FORBIDDEN"), eq("/api/.env"), eq("GET"), anyString(), contains("uid=42"));
        verify(antiBotRiskService).blockPrincipal(eq("203.0.113.9"), eq(86400L), contains("uid=42"));

        verify(antiBotRiskService).addRisk(eq("user:42"), eq("203.0.113.9"), eq(80),
                eq("HONEYPOT"), eq("FORBIDDEN"), eq("/api/.env"), eq("GET"), anyString(), contains("uid=42"));
        verify(antiBotRiskService).blockPrincipal(eq("user:42"), eq(86400L), contains("uid=42"));
    }

    @Test
    @DisplayName("伪造 Googlebot 等爬虫 UA 踩蜜罐同样被记分并封禁，不再无条件免封")
    void testSpoofedSearchBotUaIsBlocked() {
        when(securityConfigPort.isRiskEnabled()).thenReturn(true);
        when(securityConfigPort.getHoneypotRiskDelta()).thenReturn(80);
        when(securityConfigPort.getHoneypotBlockSeconds()).thenReturn(86400L);
        when(securityConfigPort.getHoneypotTarpitMs()).thenReturn(0);
        when(antiBotRiskService.isIpWhitelisted("203.0.113.88")).thenReturn(false);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/system/internal/config-export");
        request.setRemoteAddr("203.0.113.88");
        request.addHeader("User-Agent", "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)");

        honeypotService.hit(request, "config-export");

        verify(antiBotRiskService).addRisk(eq("203.0.113.88"), eq("203.0.113.88"), eq(80),
                eq("HONEYPOT"), eq("FORBIDDEN"), anyString(), eq("GET"), anyString(), contains("trap=config-export"));
        verify(antiBotRiskService).blockPrincipal(eq("203.0.113.88"), eq(86400L), anyString());
    }
}
