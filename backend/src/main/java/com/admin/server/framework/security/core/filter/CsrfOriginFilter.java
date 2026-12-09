package com.admin.server.framework.security.core.filter;

import cn.hutool.core.util.StrUtil;
import com.admin.server.common.util.ClientIpUtils;
import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.RiskPrincipalResolver;
import com.admin.server.framework.security.core.RiskScoringApi;
import com.admin.server.framework.security.core.SecurityPathRules;
import com.admin.server.framework.web.core.ApiErrorResponseWriter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Set;

/**
 * CSRF 来源校验（显式防护）。
 *
 * <p><b>为什么需要：</b>Web 端凭证走 HttpOnly Cookie，浏览器会自动携带。虽然
 * {@code SameSite=Lax} 已经挡住大部分跨站 POST，但它是浏览器行为、不可审计；
 * HMAC 签名只防篡改，不防伪造（{@code /auth/session-sign-init} 对任何过滑块的人开放，
 * 攻击者可以自己拿密钥）。因此需要一层可枚举、可审计的显式校验。</p>
 *
 * <p><b>判定规则：</b>只对「写方法 + 携带 Authorization Cookie」的请求校验
 * {@code Origin}（缺失时回退 {@code Referer}）是否属于同源或配置白名单。
 * 使用请求头认证的 App/小程序天然不受 CSRF 影响，直接放行。</p>
 *
 * <p><b>为什么不用 Synchronizer Token：</b>现有前端、移动端、导出下载等多条链路
 * 都要同步改造，回归面过大。Origin 校验是浏览器强制携带、无需前端配合的方案，
 * 能以最小改动获得可审计的显式防护；后续如需更强保证，可在本类基础上叠加
 * 双重提交 Cookie。</p>
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 9)
public class CsrfOriginFilter extends OncePerRequestFilter {

    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "DELETE", "PATCH");

    /** 与 sa-token.token-name 保持一致 */
    private static final String AUTH_COOKIE_NAME = "Authorization";

    /**
     * 登录前引导接口：此时没有有效会话 Cookie，或本身就需要匿名可达。
     * 已登录用户访问这些路径时不校验来源，避免登录/换绑链路被误伤。
     */
    private static final Set<String> EXEMPT_PATHS = Set.of(
            "/auth/login",
            "/auth/register",
            "/auth/captcha",
            "/auth/slider-challenge",
            "/auth/slider-verify",
            "/auth/sms-code",
            "/auth/sms-code/verify",
            "/auth/email-code",
            "/auth/forgot-password/check",
            "/auth/forgot-password/sms-code",
            "/auth/forgot-password/reset",
            "/auth/session-sign-init",
            "/auth/config",
            "/auth/sm2-public-key"
    );

    @Value("${app.cors.allowed-origins:}")
    private String allowedOrigins;

    private final ApiErrorResponseWriter errorResponseWriter;

    private final RiskScoringApi riskScoringApi;

    @Autowired
    public CsrfOriginFilter(ApiErrorResponseWriter errorResponseWriter, RiskScoringApi riskScoringApi) {
        this.errorResponseWriter = errorResponseWriter;
        this.riskScoringApi = riskScoringApi;
    }

    /** 兼容既有单测构造器 */
    public CsrfOriginFilter(ApiErrorResponseWriter errorResponseWriter) {
        this(errorResponseWriter, null);
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        if (!WRITE_METHODS.contains(request.getMethod().toUpperCase())) {
            filterChain.doFilter(request, response);
            return;
        }
        // 只有 Cookie 认证的请求存在 CSRF 面；Header 认证由浏览器同源策略天然隔离
        if (!hasAuthCookie(request)) {
            filterChain.doFilter(request, response);
            return;
        }
        String path = SecurityPathRules.stripApiPrefix(SecurityPathRules.resolvePath(request));
        if (EXEMPT_PATHS.contains(path)) {
            filterChain.doFilter(request, response);
            return;
        }
        // 优先校验浏览器现代 Fetch Metadata 信号：显式跨站写请求直接拒绝
        String fetchSite = request.getHeader("Sec-Fetch-Site");
        if (StrUtil.isNotBlank(fetchSite) && "cross-site".equalsIgnoreCase(fetchSite.trim())) {
            log.warn("[CSRF] 拒绝 Sec-Fetch-Site=cross-site 写请求: path={}, method={}, ip={}",
                    path, request.getMethod(), resolveClientIpQuietly(request));
            reportCsrfRisk(request, path, "CSRF 拦截：Sec-Fetch-Site=cross-site 跨站写请求");
            errorResponseWriter.write(response, 403, "请求已被拒绝：跨站来源不被允许");
            return;
        }

        String origin = resolveOrigin(request);
        if (origin == null) {
            // 仅当浏览器明确声明同源/同站（Sec-Fetch-Site=same-origin / same-site）时允许缺 Origin/Referer；
            // 防止攻击页通过 Referrer-Policy: no-referrer 剥离来源头绕过 CSRF 校验。
            if (StrUtil.isNotBlank(fetchSite)
                    && ("same-origin".equalsIgnoreCase(fetchSite.trim())
                    || "same-site".equalsIgnoreCase(fetchSite.trim()))) {
                filterChain.doFilter(request, response);
                return;
            }
            log.warn("[CSRF] 拒绝缺少有效来源头的 Cookie 写请求: path={}, method={}, fetchSite={}, ip={}",
                    path, request.getMethod(), fetchSite, resolveClientIpQuietly(request));
            reportCsrfRisk(request, path, "CSRF 拦截：Cookie 写请求缺少有效 Origin/Referer 来源头");
            errorResponseWriter.write(response, 403, "请求已被拒绝：缺少有效的同源来源校验头");
            return;
        }
        if (isAllowedOrigin(origin, request)) {
            filterChain.doFilter(request, response);
            return;
        }
        log.warn("[CSRF] 拒绝跨站写请求: origin={}, path={}, method={}, ip={}",
                origin, path, request.getMethod(), resolveClientIpQuietly(request));
        reportCsrfRisk(request, path, "CSRF 拦截：非法跨站来源 origin=" + origin);
        errorResponseWriter.write(response, 403, "请求已被拒绝：跨站来源不被允许");
    }

    private String resolveClientIpQuietly(HttpServletRequest request) {
        try {
            return ClientIpUtils.resolve(request);
        } catch (Exception e) {
            return request.getRemoteAddr();
        }
    }

    private void reportCsrfRisk(HttpServletRequest request, String path, String reason) {
        if (riskScoringApi == null) {
            return;
        }
        try {
            // CSRF 跨站拦截按来源 IP 计分：防止恶意页面诱导已登录用户发出数次跨站请求「借刀杀人」把受害者账号刷封
            RiskPrincipal subject = RiskPrincipal.ofIp(resolveClientIpQuietly(request));
            riskScoringApi.addRisk(subject, 25, "CSRF_BLOCK", "BLOCKED",
                    path, request.getMethod(), request.getHeader("User-Agent"), reason);
        } catch (Exception e) {
            log.debug("记录 CSRF 风险分失败: path={}, error={}", path, e.getMessage());
        }
    }

    private boolean hasAuthCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return false;
        }
        for (Cookie cookie : cookies) {
            if (AUTH_COOKIE_NAME.equals(cookie.getName()) && StrUtil.isNotBlank(cookie.getValue())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 解析请求来源：优先 Origin，缺失时回退 Referer 的 scheme://host[:port]。
     *
     * @return 规范化来源；无法解析时返回 null（视为非浏览器客户端）
     */
    private String resolveOrigin(HttpServletRequest request) {
        String origin = request.getHeader("Origin");
        if (StrUtil.isNotBlank(origin)) {
            return origin.trim();
        }
        String referer = request.getHeader("Referer");
        if (StrUtil.isBlank(referer)) {
            return null;
        }
        try {
            URI uri = URI.create(referer.trim());
            if (uri.getScheme() == null || uri.getHost() == null) {
                return null;
            }
            int port = uri.getPort();
            return uri.getScheme() + "://" + uri.getHost() + (port > 0 ? ":" + port : "");
        } catch (Exception e) {
            return null;
        }
    }

    private boolean isAllowedOrigin(String origin, HttpServletRequest request) {
        // 沙箱 iframe 会发送字符串 "null"，不能当作合法来源
        if ("null".equalsIgnoreCase(origin)) {
            return false;
        }
        if (sameOrigin(origin, request)) {
            return true;
        }
        if (StrUtil.isBlank(allowedOrigins)) {
            return false;
        }
        for (String pattern : allowedOrigins.split(",")) {
            String clean = pattern.trim();
            if (!clean.isEmpty() && matchesPattern(clean, origin)) {
                return true;
            }
        }
        return false;
    }

    private boolean sameOrigin(String origin, HttpServletRequest request) {
        String scheme = request.getScheme();
        String host = request.getServerName();
        int port = request.getServerPort();
        boolean defaultPort = ("http".equalsIgnoreCase(scheme) && port == 80)
                || ("https".equalsIgnoreCase(scheme) && port == 443);
        String expected = scheme + "://" + host + (defaultPort ? "" : ":" + port);
        return expected.equalsIgnoreCase(origin);
    }

    /**
     * 支持 {@code *} 通配的 Origin 匹配，例如 {@code https://*.example.com}、{@code http://localhost:*}。
     *
     * <p>先验证 origin 为合法的纯 {@code scheme://host[:port]}（拒绝 userinfo、query、fragment、反斜杠等），
     * 并将通配符严格收敛到主机名字符集，防止 {@code https://evil.com@.example.com} 之类绕过。</p>
     */
    private boolean matchesPattern(String pattern, String origin) {
        if (!isCanonicalOrigin(origin)) {
            return false;
        }
        if (pattern.equalsIgnoreCase(origin)) {
            return true;
        }
        if (!pattern.contains("*")) {
            return false;
        }
        // 先逐字符安全转义正则元字符，仅将 * 映射为严格子域/端口字符类
        StringBuilder regex = new StringBuilder("(?i)^");
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            if (c == '*') {
                boolean isPortWildcard = i > 0 && pattern.charAt(i - 1) == ':';
                regex.append(isPortWildcard ? "[0-9]+" : "[a-zA-Z0-9.-]+");
            } else if ("\\.^$+?|()[]{}".indexOf(c) >= 0) {
                regex.append('\\').append(c);
            } else {
                regex.append(c);
            }
        }
        regex.append('$');
        return origin.matches(regex.toString());
    }

    /** 确认 Origin 为标准 scheme://host[:port]，无路径、参数、片段或 userinfo */
    private boolean isCanonicalOrigin(String origin) {
        if (StrUtil.isBlank(origin) || origin.contains("@") || origin.contains("?")
                || origin.contains("#") || origin.contains("\\")) {
            return false;
        }
        try {
            URI uri = URI.create(origin);
            String scheme = uri.getScheme();
            if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
                return false;
            }
            return StrUtil.isNotBlank(uri.getHost()) && uri.getUserInfo() == null
                    && StrUtil.isBlank(uri.getPath());
        } catch (Exception e) {
            return false;
        }
    }
}
