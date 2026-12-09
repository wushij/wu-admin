package com.admin.server.framework.security.core;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 蜜罐路径集中定义。
 *
 * <p>包含两部分诱饵路由：</p>
 * <ol>
 *   <li>自定义内部前缀 {@link #PREFIX}（{@code /system/internal/**}），承接 {@code robots.txt}
 *       与前端元数据诱饵引导的定向爬虫；</li>
 *   <li>高频全网漏扫路径（{@code /.env}、{@code /.git/config}、{@code /backup.sql}、
 *       {@code /druid/**}、{@code /phpMyAdmin/**}、{@code /wp-login.php} 等），用于捕获自动化盲扫工具。</li>
 * </ol>
 *
 * <p>以上路径下**不得**挂载任何真实业务接口，否则真实接口会被蜜罐处理器接管并返回伪造数据。</p>
 *
 * <p>注意 servletPath 与 requestURI 的差异：context-path 为 {@code /api}，
 * 匹配前统一剥离 {@code /api} 前缀，确保过滤器链与控制器口径一致。</p>
 */
public final class HoneypotPaths {

    /** 蜜罐统一前缀（不含 context-path） */
    public static final String PREFIX = "/system/internal";

    /** 供 Spring MVC 与 AntPathMatcher 使用的通配形式 */
    public static final String PREFIX_ANT = PREFIX + "/**";

    /** 带 context-path 的前缀，用于按 requestURI 匹配 */
    public static final String PREFIX_WITH_CONTEXT = "/api" + PREFIX;

    /** 精确匹配的高危漏扫诱饵路径（不含 context-path，全小写比较） */
    private static final Set<String> EXACT_DECOY_PATHS = Set.of(
            "/.env",
            "/.env.local",
            "/.env.prod",
            "/.env.production",
            "/.git/config",
            "/.git/head",
            "/backup.sql",
            "/dump.sql",
            "/db.sql",
            "/wp-login.php"
    );

    /** 前缀匹配的高危漏扫目录（不含 context-path，全小写比较） */
    private static final List<String> PREFIX_DECOY_PATHS = List.of(
            PREFIX,
            "/druid",
            "/phpmyadmin"
    );

    private HoneypotPaths() {
    }

    /**
     * 判断路径是否属于蜜罐诱饵路径。
     *
     * @param path servletPath 或 requestURI 均可
     * @return 是否命中任意蜜罐诱饵规则
     */
    public static boolean matches(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        String stripped = SecurityPathRules.stripApiPrefix(SecurityPathRules.normalizePath(path));
        if (stripped.isEmpty()) {
            return false;
        }
        String lower = stripped.toLowerCase(Locale.ROOT);
        if (EXACT_DECOY_PATHS.contains(lower)) {
            return true;
        }
        for (String prefix : PREFIX_DECOY_PATHS) {
            if (prefix.equals(lower) || lower.startsWith(prefix + "/")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 从请求路径中解析诱饵标识：
     * <ul>
     *   <li>{@code /api/system/internal/db-backup} → {@code db-backup}</li>
     *   <li>{@code /api/.env} / {@code /.env.prod} → {@code dotenv}</li>
     *   <li>{@code /api/.git/config} → {@code git-config}</li>
     *   <li>{@code /api/backup.sql} → {@code backup-sql}</li>
     *   <li>{@code /api/druid/index.html} → {@code druid}</li>
     *   <li>{@code /api/phpMyAdmin/index.php} → {@code phpmyadmin}</li>
     *   <li>{@code /api/wp-login.php} → {@code wp-login}</li>
     * </ul>
     *
     * @param path 请求路径
     * @return 诱饵标识，无法解析时返回 {@code unknown}
     */
    public static String resolveTrapId(String path) {
        if (path == null || path.isEmpty()) {
            return "unknown";
        }
        String stripped = SecurityPathRules.stripApiPrefix(SecurityPathRules.normalizePath(path));
        if (stripped.isEmpty()) {
            return "unknown";
        }
        String lower = stripped.toLowerCase(Locale.ROOT);
        if (PREFIX.equals(lower)) {
            return "unknown";
        }
        if (lower.startsWith(PREFIX + "/")) {
            String rest = stripped.substring(PREFIX.length() + 1);
            int slash = rest.indexOf('/');
            if (slash >= 0) {
                rest = rest.substring(0, slash);
            }
            return rest.isEmpty() ? "unknown" : rest;
        }
        if (lower.equals("/.env") || lower.startsWith("/.env.")) {
            return "dotenv";
        }
        if (lower.equals("/.git/config") || lower.equals("/.git/head")) {
            return "git-config";
        }
        if (lower.equals("/backup.sql") || lower.equals("/dump.sql") || lower.equals("/db.sql")) {
            return "backup-sql";
        }
        if (lower.equals("/druid") || lower.startsWith("/druid/")) {
            return "druid";
        }
        if (lower.equals("/phpmyadmin") || lower.startsWith("/phpmyadmin/")) {
            return "phpmyadmin";
        }
        if (lower.equals("/wp-login.php")) {
            return "wp-login";
        }
        return "unknown";
    }
}
