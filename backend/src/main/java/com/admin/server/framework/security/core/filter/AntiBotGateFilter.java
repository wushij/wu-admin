package com.admin.server.framework.security.core.filter;
import lombok.RequiredArgsConstructor;

import com.admin.server.common.util.ClientIpUtils;
import com.admin.server.framework.security.core.HoneypotPaths;
import com.admin.server.framework.security.core.SecurityPathRules;
import com.admin.server.framework.web.core.ApiErrorResponseWriter;
import com.admin.server.framework.config.DynamicConfigProvider;
import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.RiskPrincipalResolver;
import com.admin.server.framework.security.core.RiskScoringApi;
import com.admin.server.framework.security.core.SliderChallengeVerifier;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RScoredSortedSet;
import org.redisson.api.RedissonClient;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 全路径风控门禁：IP 封禁、爬虫 UA 嗅探、行为识别与风控挑战。
 *
 * <p>与 {@link ApiSecurityFilter} 分离，确保即使请求命中签名/加密排除路径
 * （例如 {@code /files} 文件直出、{@code /ws}、{@code /doc.html}），
 * 也无法绕过封禁和 UA 风控。</p>
 *
 * <p>性能约束：门禁路径每个请求只做一次封禁查询；行为识别只在「带分页参数的 GET」
 * 和「导出/下载类路径」上触发，正常业务请求不产生额外 Redis 开销。</p>
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 5)
@RequiredArgsConstructor
public class AntiBotGateFilter extends OncePerRequestFilter {

    /** 健康检查、站点图标、错误页不参与嗅探，避免监控探针被误伤 */
    private static final Set<String> SKIP_PREFIXES = Set.of(
            "/actuator",
            "/favicon.ico",
            "/error"
    );

    /** 分页参数名，兼容不同前端组件的写法 */
    private static final String[] PAGE_PARAM_NAMES = {"pageNo", "pageNum", "page", "currentPage"};

    /** 导出/下载类路径特征 */
    private static final String[] EXPORT_HINTS = {"/export", "/download"};

    /** 行为统计窗口（秒） */
    private static final int BEHAVIOR_WINDOW_SECONDS = 60;

    /** 同一主体同类行为事件的冷却时间（秒），避免一次遍历反复加分直接顶到封禁 */
    private static final int BEHAVIOR_COOLDOWN_SECONDS = 120;

    /** 风控挑战豁免路径（剥离 /api 前缀）：滑块验证接口本身必须豁免，否则高风险主体完成滑块时会被自己死锁拦住 */
    private static final Set<String> CHALLENGE_EXEMPT_PATHS = Set.of(
            "/auth/slider-verify",
            "/auth/logout",
            "/auth/session-sign-init",
            "/auth/login",
            "/auth/register",
            "/auth/forgot-password/reset"
    );

    /** 不纳入 404 路径扫描统计的静态资源后缀 */
    private static final Set<String> STATIC_404_SUFFIXES = Set.of(
            ".ico", ".map", ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".css", ".js", ".woff", ".woff2"
    );

    private static final String PAGE_SCAN_KEY_PREFIX = "security:risk:page:";
    private static final String EXPORT_KEY_PREFIX = "security:risk:export:";
    private static final String PATH_SCAN_KEY_PREFIX = "security:risk:scan404:";
    private static final String COOLDOWN_KEY_PREFIX = "security:risk:cd:";

    private final RiskScoringApi antiBotRiskService;

    private final ApiErrorResponseWriter errorResponseWriter;

    private final DynamicConfigProvider dynamicConfigProvider;

    private final RedissonClient redissonClient;

    private final SliderChallengeVerifier sliderCaptchaService;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = SecurityPathRules.normalizePath(request.getRequestURI());
        for (String prefix : SKIP_PREFIXES) {
            if (uri.equals(prefix) || uri.startsWith(prefix + "/")
                    || uri.equals("/api" + prefix) || uri.startsWith("/api" + prefix + "/")) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String clientIp = ClientIpUtils.resolve(request);
        String normalizedUri = SecurityPathRules.normalizePath(request.getRequestURI());
        boolean riskEnabled = dynamicConfigProvider.isRiskEnabled();

        // 风控白名单 IP（如公司办公出口、监控探针、支付网关）：豁免 IP 级封禁、UA 拦截、行为识别与风控挑战；
        // 账号级封禁仍由下游 SaTokenAuthenticationFilter 独立执行，确保不掩盖已封账号。
        boolean ipWhitelisted = false;
        if (riskEnabled) {
            try {
                ipWhitelisted = antiBotRiskService.isIpWhitelisted(clientIp);
            } catch (Exception e) {
                log.debug("读取风控白名单状态失败: ip={}, reason={}", clientIp, e.getMessage());
            }
        }
        if (ipWhitelisted) {
            filterChain.doFilter(request, response);
            return;
        }

        // 风控总开关关闭即全部失效：已写入的封禁标记、UA 拦截与挑战均不再拦截，避免应急关闭风控后仍有人被拒绝
        boolean blocked;
        try {
            blocked = riskEnabled && antiBotRiskService.isBlocked(clientIp);
        } catch (Exception e) {
            // 风控存储故障时优先保证站点可用，不能让静态文件与登录页一起不可用
            log.warn("反爬门禁读取封禁状态失败，按放行处理: ip={}, reason={}", clientIp, e.getMessage());
            blocked = false;
        }
        if (blocked) {
            errorResponseWriter.write(response, 403,
                    "请求已被拒绝：当前网络环境风险过高已被系统临时限制，请稍后再试");
            return;
        }

        // 仅当蜜罐功能开启时，诱饵路径放行给蜜罐处理器记录 HONEYPOT 事件并封禁；
        // 蜜罐关闭时不得豁免，避免扫描器探测 /api/system/internal/* 时绕过 UA 拦截与 404 路径扫描检测。
        if (dynamicConfigProvider.isHoneypotEnabled() && HoneypotPaths.matches(normalizedUri)) {
            filterChain.doFilter(request, response);
            return;
        }

        String userAgent = request.getHeader("User-Agent");
        if (riskEnabled) {
            String matchedUa = antiBotRiskService.matchBlockedUserAgent(userAgent);
            if (matchedUa != null) {
                try {
                    RiskPrincipal subject = RiskPrincipalResolver.resolve(request);
                    antiBotRiskService.addRisk(subject, 40, "UA_BLOCK", "BLOCKED",
                            normalizedUri, request.getMethod(), userAgent,
                            "命中自动化脚本/爬虫指纹: " + matchedUa);
                } catch (Exception e) {
                    log.warn("记录 UA 风险分失败: ip={}, reason={}", clientIp, e.getMessage());
                }
                errorResponseWriter.write(response, 403, "请求已被拒绝：检测到自动化爬虫工具访问");
                return;
            }
        }

        if (riskEnabled && dynamicConfigProvider.isRiskBehaviorEnabled()) {
            try {
                inspectBehavior(request, normalizedUri, userAgent);
            } catch (Exception e) {
                // 行为识别是增强能力，异常不能把正常请求拦下来
                log.warn("行为风控执行失败: ip={}, reason={}", clientIp, e.getMessage());
            }
        }

        if (rejectIfChallengeRequired(request, response, normalizedUri, clientIp, userAgent)) {
            return;
        }

        filterChain.doFilter(request, response);

        // 404 路径扫描探测（目录/漏洞爆破识别）：仅在响应 404 时才触达 Redis，正常请求零开销
        if (riskEnabled && dynamicConfigProvider.isRiskBehaviorEnabled()
                && response.getStatus() == HttpServletResponse.SC_NOT_FOUND) {
            try {
                inspectNotFoundScan(request, normalizedUri, clientIp, userAgent);
            } catch (Exception e) {
                log.debug("404 路径扫描检测异常: ip={}, reason={}", clientIp, e.getMessage());
            }
        }
    }

    /**
     * 行为识别：翻页遍历与批量导出。
     *
     * <p>导出识别兼容 GET/POST，翻页识别覆盖带分页参数的 GET；
     * 计数与冷却均按 {@link RiskPrincipal} 维度隔离，避免 NAT 办公网同出口多位员工互相牵连误杀。</p>
     */
    private void inspectBehavior(HttpServletRequest request, String normalizedUri, String userAgent) {
        String method = request.getMethod();
        boolean isGet = "GET".equalsIgnoreCase(method);
        boolean isPost = "POST".equalsIgnoreCase(method);
        if (!isGet && !isPost) {
            return;
        }

        if (isExportPath(normalizedUri)) {
            RiskPrincipal subject = RiskPrincipalResolver.resolve(request);
            // 每次导出使用唯一成员写入滑动窗口，修复原先传常量 "export" 导致 ZSET 计数永远为 1 的缺陷
            String uniqueMember = System.currentTimeMillis() + ":" + UUID.randomUUID();
            long count = recordAndCount(EXPORT_KEY_PREFIX, subject.key(), uniqueMember);
            int threshold = dynamicConfigProvider.getRiskExportThreshold();
            if (count >= threshold && acquireCooldown(subject.key(), "export")) {
                antiBotRiskService.addRisk(subject, 30, "BULK_EXPORT", "WARNING",
                        normalizedUri, method, userAgent,
                        "批量导出/下载异常：" + BEHAVIOR_WINDOW_SECONDS + " 秒内 " + count + " 次");
            }
            return;
        }

        if (!isGet) {
            return;
        }
        String pageValue = firstPresentParameter(request, PAGE_PARAM_NAMES);
        if (pageValue == null) {
            return;
        }
        long pageNo = parseLong(pageValue);
        if (pageNo <= 0) {
            return;
        }
        RiskPrincipal subject = RiskPrincipalResolver.resolve(request);
        // 成员绑定「接口路径 + 页码」：同一页反复刷新不重复计数，切换不同模块查第 1 页也不会互相叠加
        String pageMember = normalizedUri + "#" + pageNo;
        long distinctPages = recordAndCount(PAGE_SCAN_KEY_PREFIX, subject.key(), pageMember);
        int threshold = dynamicConfigProvider.getRiskPageScanThreshold();
        if (distinctPages >= threshold && acquireCooldown(subject.key(), "page")) {
            antiBotRiskService.addRisk(subject, 25, "PAGE_SCAN", "WARNING",
                    normalizedUri, method, userAgent,
                    "翻页遍历异常：" + BEHAVIOR_WINDOW_SECONDS + " 秒内访问 " + distinctPages + " 个不同页码");
        }
    }

    /**
     * 404 路径扫描探测：统计窗口内同一风险主体访问的不同 404 路径数，识别目录爆破与漏洞探测工具。
     */
    private void inspectNotFoundScan(HttpServletRequest request, String normalizedUri,
                                     String clientIp, String userAgent) {
        if (normalizedUri == null || normalizedUri.isEmpty() || isStatic404Path(normalizedUri)) {
            return;
        }
        int threshold = dynamicConfigProvider.getRiskPathScanThreshold();
        if (threshold <= 0) {
            return;
        }
        // 计数、冷却与记分使用完全一致的 RiskPrincipal 维度，杜绝 NAT 出口 IP 记到无辜已登录员工账号头上
        RiskPrincipal subject = RiskPrincipalResolver.resolve(request);
        long distinctPaths = recordAndCount(PATH_SCAN_KEY_PREFIX, subject.key(), normalizedUri);
        if (distinctPaths >= threshold && acquireCooldown(subject.key(), "scan404")) {
            antiBotRiskService.addRisk(subject, 35, "PATH_SCAN", "WARNING",
                    normalizedUri, request.getMethod(), userAgent,
                    "疑似目录/接口扫描：" + BEHAVIOR_WINDOW_SECONDS + " 秒内命中 " + distinctPaths + " 个不同 404 路径");
        }
    }

    private boolean isStatic404Path(String uri) {
        String lower = uri.toLowerCase(Locale.ROOT);
        for (String suffix : STATIC_404_SUFFIXES) {
            if (lower.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 记录一次行为并返回窗口内的去重计数。
     */
    private long recordAndCount(String prefix, String principal, String member) {
        String key = prefix + principal;
        long now = System.currentTimeMillis();
        long from = now - BEHAVIOR_WINDOW_SECONDS * 1000L;
        RScoredSortedSet<String> set = redissonClient.getScoredSortedSet(key);
        set.add(now, member);
        set.expire(Duration.ofSeconds(BEHAVIOR_WINDOW_SECONDS + 60L));
        set.removeRangeByScore(Double.NEGATIVE_INFINITY, true, (double) from, false);
        return set.count((double) from, true, (double) now, true);
    }

    /**
     * 同类事件冷却：返回 true 表示本次允许记分。
     */
    private boolean acquireCooldown(String principal, String type) {
        try {
            return redissonClient.getBucket(COOLDOWN_KEY_PREFIX + type + ":" + principal)
                    .setIfAbsent("1", Duration.ofSeconds(BEHAVIOR_COOLDOWN_SECONDS));
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 风控挑战：开启后，达到挑战等级的主体发起写操作或敏感导出类 GET 请求时必须先完成安全验证。
     */
    private boolean rejectIfChallengeRequired(HttpServletRequest request, HttpServletResponse response,
                                              String normalizedUri, String clientIp, String userAgent) throws IOException {
        // 总开关关闭时历史风险分不再触发挑战
        if (!dynamicConfigProvider.isRiskEnabled() || !dynamicConfigProvider.isRiskChallengeEnabled()) {
            return false;
        }
        boolean isWrite = isWriteMethod(request.getMethod());
        boolean isSensitiveGetExport = "GET".equalsIgnoreCase(request.getMethod()) && isExportPath(normalizedUri);
        if (!isWrite && !isSensitiveGetExport) {
            return false;
        }
        // 豁免滑块校验、登出、会话协商等基础认证写路径，彻底防止触发挑战后提交滑块验证进入死锁
        String strippedPath = SecurityPathRules.stripApiPrefix(normalizedUri);
        if (CHALLENGE_EXEMPT_PATHS.contains(strippedPath)) {
            return false;
        }
        RiskPrincipal subject;
        try {
            subject = RiskPrincipalResolver.resolve(request);
        } catch (Exception e) {
            return false;
        }
        if (!antiBotRiskService.isChallengeRequired(subject)) {
            return false;
        }
        // 前端完成滑块验证后重放原请求，携带 X-Slider-Ticket 作为一次性豁免凭证（强制校验 risk 专用场景）
        String ticket = request.getHeader("X-Slider-Ticket");
        if (ticket != null && !ticket.isBlank()) {
            String trimmedTicket = ticket.trim();
            if (isRecentConcurrentPassTicket(subject, trimmedTicket)) {
                return false;
            }
            String error = sliderCaptchaService.verifyAndConsume(trimmedTicket, null, "risk", clientIp);
            if (error == null) {
                markRecentConcurrentPassTicket(subject, trimmedTicket);
                antiBotRiskService.markChallengePassed(subject);
                return false;
            }
            // 并发请求几乎同时携带同一票据重放时，若首个请求已在微秒级完成消费并标记挑战通过，直接放行
            if (!antiBotRiskService.isChallengeRequired(subject)
                    || isRecentConcurrentPassTicket(subject, trimmedTicket)) {
                return false;
            }
        }
        try {
            if (acquireCooldown(subject.key(), "challenge")) {
                antiBotRiskService.addRisk(subject, 0, "RISK_CHALLENGE", "CHALLENGE",
                        normalizedUri, request.getMethod(), userAgent,
                        "高风险主体发起写操作，要求完成安全验证");
            }
        } catch (Exception ignored) {
            // 记录失败也要继续拦截
        }
        response.setHeader("X-Risk-Challenge", "slide");
        errorResponseWriter.write(response, 403, "当前操作触发风控校验，请完成安全验证后重试");
        return true;
    }

    private boolean isWriteMethod(String method) {
        return "POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method)
                || "DELETE".equalsIgnoreCase(method) || "PATCH".equalsIgnoreCase(method);
    }

    /** 记录同主体刚刚消费成功的 risk 票据（仅 5 秒并发重放窗），解决多个并发写请求同时带同一 ticket 重放竞态失败 */
    private void markRecentConcurrentPassTicket(RiskPrincipal subject, String ticket) {
        try {
            var bucket = redissonClient.<String>getBucket("security:risk:ticket-ok:" + subject.key());
            if (bucket != null) {
                bucket.set(ticket, Duration.ofSeconds(5));
            }
        } catch (Exception ignored) {
        }
    }

    private boolean isRecentConcurrentPassTicket(RiskPrincipal subject, String ticket) {
        try {
            var bucket = redissonClient.<String>getBucket("security:risk:ticket-ok:" + subject.key());
            return bucket != null && ticket.equals(bucket.get());
        } catch (Exception ignored) {
            return false;
        }
    }

    private boolean isExportPath(String uri) {
        if (uri == null) {
            return false;
        }
        String lower = uri.toLowerCase();
        for (String hint : EXPORT_HINTS) {
            if (lower.contains(hint)) {
                return true;
            }
        }
        return false;
    }

    private String firstPresentParameter(HttpServletRequest request, String[] names) {
        for (String name : names) {
            String value = request.getParameter(name);
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private long parseLong(String raw) {
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
