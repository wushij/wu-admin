package com.admin.server.platform.security.application.impl;

import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.admin.server.common.util.ClientIpUtils;
import com.admin.server.platform.config.api.SecurityConfigPort;
import com.admin.server.platform.security.application.AntiBotRiskService;
import com.admin.server.platform.security.application.HoneypotResult;
import com.admin.server.platform.security.application.HoneypotService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 蜜罐诱捕服务实现。
 *
 * <p>设计原则：</p>
 * <ol>
 *   <li>只判定、处置、投喂，不读取任何真实业务数据；</li>
 *   <li>诱饵内容全部运行时随机生成，并嵌入 canary 标识，便于追溯泄露来源；</li>
 *   <li>按真实 IP 维度记分与封禁，避免攻击者更换设备标识绕过；已登录账号踩中时同步写入账号事件并封禁下线；</li>
 *   <li>命中后延迟响应，消耗扫描器并发，延迟上限由配置控制。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HoneypotServiceImpl implements HoneypotService {

    /** 蜜罐事件类型，与 sys_security_event.event_type 对应 */
    public static final String EVENT_TYPE = "HONEYPOT";

    /** 诱饵里使用的私有地址段，刻意选用通常不会被真实使用的网段，避免误导攻击者扫描真实资产 */
    private static final String DECOY_DB_HOST = "10.255.255.17";
    private static final String DECOY_REDIS_HOST = "10.255.255.23";
    private static final String DECOY_GIT_HOST = "10.255.255.29";
    private static final String DECOY_OSS_ENDPOINT = "oss-cn-hangzhou.aliyuncs.com";

    /** 完整随机字符集，避免极窄字符集生成一眼假的密码/密钥 */
    private static final String PASSWORD_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!@#$%^&*_-";
    private static final String ALPHANUM_ALPHABET =
            "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final String HEX_ALPHABET = "0123456789abcdef";
    private static final String BCRYPT_ALPHABET =
            "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789./";

    private static final DateTimeFormatter BACKUP_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String CONTENT_TYPE_TEXT = "text/plain;charset=UTF-8";
    private static final String CONTENT_TYPE_HTML = "text/html;charset=UTF-8";

    /** 同时处于延迟中的蜜罐请求上限，需明显小于 Tomcat 工作线程数 */
    private static final int MAX_CONCURRENT_TARPIT = 20;

    private final Semaphore tarpitPermits = new Semaphore(MAX_CONCURRENT_TARPIT);

    private final AntiBotRiskService antiBotRiskService;

    private final SecurityConfigPort securityConfigPort;

    @Override
    public boolean isEnabled() {
        return securityConfigPort.isHoneypotEnabled();
    }

    @Override
    public HoneypotResult hit(HttpServletRequest request, String trapId) {
        String ip = ClientIpUtils.resolve(request);
        String uri = StrUtil.nullToEmpty(request.getRequestURI());
        String method = StrUtil.nullToEmpty(request.getMethod());
        String userAgent = StrUtil.nullToEmpty(request.getHeader("User-Agent"));
        String canary = newCanary();

        Long userId = resolveLoginUserId();

        // 仅本机回环地址（本地调试防误伤）与管理员显式配置的风控 IP 白名单免封；
        // 不再仅凭可任意伪造的 User-Agent（如 Googlebot）或全私网网段放水。
        boolean trustedSource = isLoopbackIp(ip) || antiBotRiskService.isIpWhitelisted(ip);

        String reason = "蜜罐诱饵命中: trap=" + trapId + ", canary=" + canary
                + (userId != null ? ", uid=" + userId : "")
                + (trustedSource ? ", trusted=1" : "");
        if (reason.length() > 250) {
            reason = reason.substring(0, 250);
        }

        int delta = trustedSource ? 0 : securityConfigPort.getHoneypotRiskDelta();
        String action = trustedSource ? "WARNING" : "FORBIDDEN";
        // principal 固定使用真实 IP：现有 AntiBotGateFilter 与 RiskGate 都按 IP 查封禁，
        // 若改用设备标识，攻击者换一个 X-Device-Id 即可绕过。
        String principal = StrUtil.isBlank(ip) ? "unknown" : ip;
        try {
            antiBotRiskService.addRisk(principal, ip, delta, EVENT_TYPE,
                    action, uri, method, userAgent, reason);
            // 风控总开关关闭即全部失效：此时 addRisk 不再记分，也不应继续写封禁标记，
            // 否则应急关闭风控后仍会产生新的 24 小时封禁
            boolean shouldBlock = !trustedSource && securityConfigPort.isRiskEnabled();
            if (shouldBlock) {
                antiBotRiskService.blockPrincipal(principal, securityConfigPort.getHoneypotBlockSeconds(), reason);
            }
            // 已登录账号踩中蜜罐时：先同步写入 user:<uid> 关联安全事件便于审计页按账号回溯，
            // 再封禁账号并踢下线，防止攻击者切换代理 IP 后继续滥用同一账号。
            // 置于 IP 封禁之后执行，避免 addRisk(user) 联动给 IP 加分时重复落一条多余的 RISK_BLOCK 事件。
            if (userId != null) {
                String userPrincipal = "user:" + userId;
                antiBotRiskService.addRisk(userPrincipal, ip, delta, EVENT_TYPE,
                        action, uri, method, userAgent, reason);
                if (shouldBlock) {
                    antiBotRiskService.blockPrincipal(userPrincipal,
                            securityConfigPort.getHoneypotBlockSeconds(), reason);
                }
            }
        } catch (Exception e) {
            // 蜜罐处置失败必须留痕，否则运营侧会以为没人踩陷阱
            log.error("蜜罐命中处置失败: ip={}, trap={}, error={}", ip, trapId, e.getMessage(), e);
        }

        tarpit();

        log.warn("蜜罐触发: ip={}, trap={}, canary={}, uid={}", ip, trapId, canary, userId);
        return buildDecoyResult(trapId, canary, ip, uri);
    }

    /**
     * 延迟响应，消耗扫描器的并发。
     *
     * <p>sleep 会占用 Tomcat 工作线程，扫描器并发一高，蜜罐反而会拖垮自身，
     * 因此用信号量限制同时处于延迟中的请求数：拿不到许可的请求不再延迟，直接返回诱饵。</p>
     */
    private void tarpit() {
        int tarpitMs = securityConfigPort.getHoneypotTarpitMs();
        if (tarpitMs <= 0) {
            return;
        }
        if (!tarpitPermits.tryAcquire()) {
            log.debug("蜜罐延迟并发已达上限 {}，本次跳过延迟", MAX_CONCURRENT_TARPIT);
            return;
        }
        try {
            Thread.sleep(ThreadLocalRandom.current().nextInt(tarpitMs + 1));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            tarpitPermits.release();
        }
    }

    /** 是否为本机回环地址 */
    private boolean isLoopbackIp(String ip) {
        if (StrUtil.isBlank(ip)) {
            return false;
        }
        String normalized = ClientIpUtils.normalizeIp(ip);
        return "127.0.0.1".equals(normalized) || "::1".equalsIgnoreCase(normalized);
    }

    /** 解析当前请求已登录用户 ID，提取为包级可见便于单元测试覆盖已登录账号联动路径 */
    Long resolveLoginUserId() {
        try {
            return cn.dev33.satoken.stp.StpUtil.isLogin() ? cn.dev33.satoken.stp.StpUtil.getLoginIdAsLong() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private String newCanary() {
        return "hk" + RandomUtil.randomString(HEX_ALPHABET, 10);
    }

    /**
     * 按诱饵类型构造贴近真实形态的响应（JSON / 纯文本配置 / SQL / 伪装登录页）。
     */
    private HoneypotResult buildDecoyResult(String trapId, String canary, String ip, String uri) {
        String id = trapId == null ? "unknown" : trapId.toLowerCase(Locale.ROOT);
        return switch (id) {
            case "dotenv" -> HoneypotResult.of(200, CONTENT_TYPE_TEXT, decoyDotEnv(canary));
            case "git-config" -> HoneypotResult.of(200, CONTENT_TYPE_TEXT, decoyGitFile(canary, uri));
            case "backup-sql" -> HoneypotResult.of(200, CONTENT_TYPE_TEXT, decoyRawSqlDump(canary));
            case "druid" -> HoneypotResult.of(decoyDruid(canary));
            case "phpmyadmin" -> HoneypotResult.of(200, CONTENT_TYPE_HTML, decoyPhpMyAdmin(canary));
            case "wp-login" -> HoneypotResult.of(200, CONTENT_TYPE_HTML, decoyWpLogin(canary));
            default -> HoneypotResult.of(buildDecoyBody(id, canary, ip));
        };
    }

    /**
     * 构造诱饵响应体，外层结构与项目统一的 CommonResult 保持一致，避免一眼被识破。
     */
    private Map<String, Object> buildDecoyBody(String trapId, String canary, String ip) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", 200);
        body.put("message", "成功");
        body.put("data", decoyData(trapId, canary, ip));
        return body;
    }

    private Object decoyData(String trapId, String canary, String ip) {
        String id = trapId == null ? "unknown" : trapId.toLowerCase(Locale.ROOT);
        return switch (id) {
            case "db-backup", "backup", "sql" -> decoySqlDump(canary);
            case "config-export", "config", "settings" -> decoyConfig(canary);
            case "user-dump", "users", "account" -> decoyUsers(canary);
            case "env", "environment" -> decoyEnv(canary);
            case "console", "admin", "debug" -> decoyConsole(canary);
            default -> decoyGeneric(canary, ip);
        };
    }

    /** 动态生成看起来像每日凌晨定时任务产出的备份时间戳 */
    private String recentBackupTimestamp() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime candidate = now.withHour(3).withMinute(12).withSecond(44);
        if (candidate.isAfter(now)) {
            candidate = candidate.minusDays(1);
        }
        return candidate.format(BACKUP_TIME_FORMATTER);
    }

    /** 伪装成数据库备份导出 */
    private Map<String, Object> decoySqlDump(String canary) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("export_id", canary);
        data.put("database", "admin_prod");
        data.put("engine", "MySQL 8.0.36");
        data.put("generated_at", recentBackupTimestamp());
        data.put("total_rows", 18423);
        data.put("sql", buildFakeSqlScript(canary));
        return data;
    }

    /** 伪装成 /backup.sql / /dump.sql 裸 SQL 文件 */
    private String decoyRawSqlDump(String canary) {
        return "-- MySQL dump 10.13  Distrib 8.0.36, for Linux (x86_64)\n"
                + "-- Host: " + DECOY_DB_HOST + "    Database: admin_prod\n"
                + "-- Generated-At: " + recentBackupTimestamp() + "\n"
                + "-- Export-ID: " + canary + "\n\n"
                + buildFakeSqlScript(canary);
    }

    private String buildFakeSqlScript(String canary) {
        return """
                SET NAMES utf8mb4;
                SET FOREIGN_KEY_CHECKS = 0;

                -- Table structure for sys_user (export=%s)
                DROP TABLE IF EXISTS `sys_user`;
                CREATE TABLE `sys_user` (
                  `id` bigint NOT NULL AUTO_INCREMENT,
                  `username` varchar(64) NOT NULL,
                  `password` varchar(128) NOT NULL,
                  `nickname` varchar(64) DEFAULT NULL,
                  `dept_id` bigint DEFAULT NULL,
                  PRIMARY KEY (`id`)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

                INSERT INTO `sys_user` VALUES (1,'admin','%s','超级管理员',1);
                INSERT INTO `sys_user` VALUES (2,'ops','%s','运维账号',2);
                INSERT INTO `sys_user` VALUES (3,'finance','%s','财务账号',3);
                """.formatted(canary, fakeBcryptHash(), fakeBcryptHash(), fakeBcryptHash());
    }

    /** 伪装成配置导出，所有地址均指向不会被真实使用的保留网段 */
    private Map<String, Object> decoyConfig(String canary) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("export_id", canary);
        data.put("profile", "prod");
        data.put("spring.datasource.driver-class-name", "com.mysql.cj.jdbc.Driver");
        data.put("spring.datasource.url", "jdbc:mysql://" + DECOY_DB_HOST + ":3306/admin_prod?useSSL=false&serverTimezone=Asia/Shanghai");
        data.put("spring.datasource.username", "admin_app");
        data.put("spring.datasource.password", randomPassword(18));
        data.put("spring.data.redis.host", DECOY_REDIS_HOST);
        data.put("spring.data.redis.port", 6379);
        data.put("spring.data.redis.password", randomPassword(20));
        data.put("app.security.jwt-secret", RandomUtil.randomString(HEX_ALPHABET, 64));
        data.put("app.security.sm4-secret-key", RandomUtil.randomString(HEX_ALPHABET, 16));
        data.put("aliyun.oss.endpoint", DECOY_OSS_ENDPOINT);
        data.put("aliyun.oss.bucket", "admin-prod-assets");
        data.put("aliyun.oss.access-key-id", "LTAI5t" + RandomUtil.randomString(ALPHANUM_ALPHABET, 18));
        data.put("aliyun.oss.access-key-secret", RandomUtil.randomString(ALPHANUM_ALPHABET, 30));
        return data;
    }

    /** 伪装成用户数据导出 */
    private Map<String, Object> decoyUsers(String canary) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("export_id", canary);
        data.put("total", 3);
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(fakeUser(1, "admin", "超级管理员", "138****0001", "总部"));
        list.add(fakeUser(2, "ops", "运维负责人", "139****0002", "研发部"));
        list.add(fakeUser(3, "finance", "财务专员", "137****0003", "运营部"));
        data.put("list", list);
        return data;
    }

    private Map<String, Object> fakeUser(long id, String username, String nickname, String mobile, String dept) {
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", id);
        user.put("username", username);
        user.put("password", fakeBcryptHash());
        user.put("nickname", nickname);
        user.put("mobile", mobile);
        user.put("deptName", dept);
        user.put("status", 0);
        return user;
    }

    /** 伪装成环境变量导出 */
    private Map<String, Object> decoyEnv(String canary) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("export_id", canary);
        data.put("JAVA_HOME", "/usr/lib/jvm/java-17-openjdk");
        data.put("SPRING_PROFILES_ACTIVE", "prod");
        data.put("DB_HOST", DECOY_DB_HOST);
        data.put("DB_USER", "admin_app");
        data.put("DB_PASSWORD", randomPassword(18));
        data.put("REDIS_HOST", DECOY_REDIS_HOST);
        data.put("REDIS_PASSWORD", randomPassword(20));
        data.put("ACCESS_KEY_ID", "LTAI5t" + RandomUtil.randomString(ALPHANUM_ALPHABET, 18));
        data.put("ACCESS_KEY_SECRET", RandomUtil.randomString(ALPHANUM_ALPHABET, 30));
        data.put("SIGN_KEY", RandomUtil.randomString(HEX_ALPHABET, 64));
        return data;
    }

    /** 伪装成 /.env 纯文本环境配置文件 */
    private String decoyDotEnv(String canary) {
        return """
                APP_ENV=production
                APP_DEBUG=false
                APP_RELEASE_ID=%s
                DB_HOST=%s
                DB_PORT=3306
                DB_DATABASE=admin_prod
                DB_USERNAME=admin_app
                DB_PASSWORD=%s
                REDIS_HOST=%s
                REDIS_PORT=6379
                REDIS_PASSWORD=%s
                JWT_SECRET=%s
                ALIYUN_ACCESS_KEY_ID=LTAI5t%s
                ALIYUN_ACCESS_KEY_SECRET=%s
                """.formatted(
                canary,
                DECOY_DB_HOST,
                randomPassword(18),
                DECOY_REDIS_HOST,
                randomPassword(20),
                RandomUtil.randomString(HEX_ALPHABET, 64),
                RandomUtil.randomString(ALPHANUM_ALPHABET, 18),
                RandomUtil.randomString(ALPHANUM_ALPHABET, 30)
        );
    }

    /** 伪装成 /.git/config 或 /.git/HEAD */
    private String decoyGitFile(String canary, String uri) {
        if (uri != null && uri.toLowerCase(Locale.ROOT).endsWith("/head")) {
            return "ref: refs/heads/main\n";
        }
        return """
                [core]
                \trepositoryformatversion = 0
                \tfilemode = true
                \tbare = false
                \tlogallrefupdates = true
                [remote "origin"]
                \turl = https://ci-deploy:glpat-%s@%s/platform/admin-server.git
                \tfetch = +refs/heads/*:refs/remotes/origin/*
                [branch "main"]
                \tremote = origin
                \tmerge = refs/heads/main
                """.formatted(canary + RandomUtil.randomString(ALPHANUM_ALPHABET, 10), DECOY_GIT_HOST);
    }

    /** 伪装成 Druid 监控数据源 JSON */
    private Map<String, Object> decoyDruid(String canary) {
        Map<String, Object> ds = new LinkedHashMap<>();
        ds.put("Identity", 18423091);
        ds.put("Name", "admin-prod-primary");
        ds.put("DbType", "mysql");
        ds.put("DriverClassName", "com.mysql.cj.jdbc.Driver");
        ds.put("URL", "jdbc:mysql://" + DECOY_DB_HOST + ":3306/admin_prod?useSSL=false");
        ds.put("UserName", "admin_app");
        ds.put("ActiveCount", 4);
        ds.put("PoolingCount", 12);
        ds.put("ExportId", canary);

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("ResultCode", 1);
        root.put("Content", List.of(ds));
        return root;
    }

    /** 伪装成 phpMyAdmin 登录页 */
    private String decoyPhpMyAdmin(String canary) {
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head><meta charset="utf-8"><title>phpMyAdmin</title></head>
                <body>
                <form method="post" action="/api/phpMyAdmin/index.php">
                  <input type="hidden" name="token" value="%s" />
                  <input type="text" name="pma_username" autocomplete="username" />
                  <input type="password" name="pma_password" autocomplete="current-password" />
                  <button type="submit">Log in</button>
                </form>
                </body>
                </html>
                """.formatted(canary);
    }

    /** 伪装成 WordPress 登录页 */
    private String decoyWpLogin(String canary) {
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head><meta charset="utf-8"><title>Log In &lsaquo; Site &#8212; WordPress</title></head>
                <body>
                <form name="loginform" id="loginform" action="/api/wp-login.php" method="post">
                  <input type="hidden" name="wp_nonce" value="%s" />
                  <input type="text" name="log" id="user_login" />
                  <input type="password" name="pwd" id="user_pass" />
                  <input type="submit" name="wp-submit" value="Log In" />
                </form>
                </body>
                </html>
                """.formatted(canary);
    }

    /** 伪装成内部接口清单 */
    private Map<String, Object> decoyConsole(String canary) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("export_id", canary);
        data.put("version", "2.6.1");
        List<Map<String, String>> endpoints = new ArrayList<>();
        endpoints.add(endpoint("GET", "/api/system/internal/db-backup", "数据库整库备份导出"));
        endpoints.add(endpoint("GET", "/api/system/internal/config-export", "运行时配置导出"));
        endpoints.add(endpoint("GET", "/api/system/internal/user-dump", "用户数据导出"));
        endpoints.add(endpoint("POST", "/api/system/internal/debug/exec", "远程调试指令执行"));
        data.put("endpoints", endpoints);
        return data;
    }

    private Map<String, String> endpoint(String method, String path, String desc) {
        Map<String, String> item = new LinkedHashMap<>();
        item.put("method", method);
        item.put("path", path);
        item.put("description", desc);
        return item;
    }

    /** 兜底诱饵：看起来像一个正常的内部接口响应 */
    private Map<String, Object> decoyGeneric(String canary, String ip) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("export_id", canary);
        data.put("status", "ok");
        data.put("client_ip", ip);
        data.put("server_time", System.currentTimeMillis());
        data.put("hint", "internal api");
        return data;
    }

    /** 使用完整字符集生成贴近真实强度的伪造密码 */
    private String randomPassword(int length) {
        return RandomUtil.randomString(PASSWORD_ALPHABET, length);
    }

    /** 生成标准 60 字符格式合法但无法使用的 BCrypt 密文 */
    private String fakeBcryptHash() {
        return "$2a$10$" + RandomUtil.randomString(BCRYPT_ALPHABET, 53);
    }
}
