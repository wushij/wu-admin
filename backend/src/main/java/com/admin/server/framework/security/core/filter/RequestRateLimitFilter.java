package com.admin.server.framework.security.core.filter;
import lombok.RequiredArgsConstructor;

import com.admin.server.common.util.ClientIpUtils;
import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.RiskPrincipalResolver;
import com.admin.server.framework.security.core.RiskScoringApi;
import com.admin.server.framework.security.core.SecurityPathRules;
import com.admin.server.framework.web.core.ApiErrorResponseWriter;
import com.admin.server.framework.config.DynamicConfigProvider;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 应用层滑动窗口限流。
 *
 * <p>Nginx 的 {@code limit_req} 只按 IP 做了较宽的粗粒度限流，且依赖部署配置；
 * 这里在应用内再按「IP + 路由分组」做一层兜底，避免单 IP 被爬虫高速拉取业务接口。
 * 采用 Redis ZSET 滑动窗口，窗口固定 60 秒，超限返回 429。</p>
 *
 * <p>关键实现约束：清理、计数、写入必须在同一段 Lua 中原子完成。
 * 之前用 {@code removeRangeByScore → add → zCard} 三次独立调用，并发请求会互相
 * 看到中间状态，实际放行量会明显超过配置上限（高并发限流失效）。</p>
 *
 * <p>与 {@link AntiBotGateFilter} 分离：封禁/UA 风控先执行，本过滤器只做频率控制。</p>
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 8)
public class RequestRateLimitFilter extends OncePerRequestFilter {

    private static final long WINDOW_SECONDS = 60L;
    /** 429 联动风控的记分冷却时间（秒），防止高频刷接口在单分钟内灌爆安全事件表 */
    private static final long RATE_LIMIT_RISK_COOLDOWN_SECONDS = 60L;
    private static final String RATE_LIMIT_RISK_CD_PREFIX = "security:risk:cd:rl:";

    /**
     * 滑动窗口原子脚本：先剔除过期记录并统计当前窗口计数，已超限时不再写入新成员（防止 429 死锁与 CC BigKey）。
     * <ul>
     *   <li>KEYS[1] 限流键</li>
     *   <li>ARGV[1] 当前毫秒时间戳</li>
     *   <li>ARGV[2] 窗口起点毫秒（now - 60000）</li>
     *   <li>ARGV[3] 请求唯一标识（避免同毫秒成员覆盖）</li>
     *   <li>ARGV[4] 键过期秒数</li>
     *   <li>ARGV[5] 阈值上限 limit</li>
     * </ul>
     * <p>返回：允许时返回写入后的计数（<= limit）；已超限不写入并返回 count + 1（> limit）。</p>
     */
    private static final RedisScript<Long> SLIDING_WINDOW_SCRIPT = new DefaultRedisScript<>("""
            local key = KEYS[1]
            local now = tonumber(ARGV[1])
            local cutoff = tonumber(ARGV[2])
            local member = ARGV[3]
            local ttl = tonumber(ARGV[4])
            local limit = tonumber(ARGV[5])
            redis.call('ZREMRANGEBYSCORE', key, 0, cutoff)
            local count = redis.call('ZCARD', key)
            if count >= limit then
                redis.call('EXPIRE', key, ttl)
                return count + 1
            end
            redis.call('ZADD', key, now, member)
            redis.call('EXPIRE', key, ttl)
            return count + 1
            """, Long.class);

    /** 静态资源、文档、WebSocket 握手和 Nginx 直出文件不参与应用层限流 */
    private static final Set<String> EXCLUDE_PREFIXES = Set.of(
            "/api/doc.html",
            "/api/v3/api-docs",
            "/api/swagger-ui",
            "/api/webjars",
            "/api/actuator",
            "/api/favicon.ico",
            "/api/error",
            "/api/ws",
            "/api/files/"
    );

    private final StringRedisTemplate stringRedisTemplate;

    private final DynamicConfigProvider dynamicConfigProvider;

    private final ApiErrorResponseWriter errorResponseWriter;

    private final RiskScoringApi riskScoringApi;

    @Autowired
    public RequestRateLimitFilter(StringRedisTemplate stringRedisTemplate,
                                  DynamicConfigProvider dynamicConfigProvider,
                                  ApiErrorResponseWriter errorResponseWriter,
                                  RiskScoringApi riskScoringApi) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.dynamicConfigProvider = dynamicConfigProvider;
        this.errorResponseWriter = errorResponseWriter;
        this.riskScoringApi = riskScoringApi;
    }

    /** 兼容既有 3 参单元测试构造器 */
    public RequestRateLimitFilter(StringRedisTemplate stringRedisTemplate,
                                  DynamicConfigProvider dynamicConfigProvider,
                                  ApiErrorResponseWriter errorResponseWriter) {
        this(stringRedisTemplate, dynamicConfigProvider, errorResponseWriter, null);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = SecurityPathRules.normalizePath(request.getRequestURI());
        if (uri == null || !uri.startsWith("/api/")) {
            return true;
        }
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        for (String prefix : EXCLUDE_PREFIXES) {
            String normalizedPrefix = prefix.endsWith("/") ? prefix.substring(0, prefix.length() - 1) : prefix;
            if (uri.equals(normalizedPrefix) || uri.startsWith(normalizedPrefix + "/")) {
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
        // 白名单 IP 免应用层限流，防止公司办公网出口或监控探针误触 429
        if (riskScoringApi != null && dynamicConfigProvider.isRiskEnabled()
                && safeIsWhitelisted(clientIp)) {
            filterChain.doFilter(request, response);
            return;
        }
        String group = resolveGroup(normalizedUri);
        int limit = resolveLimit(group);
        if (limit <= 0) {
            filterChain.doFilter(request, response);
            return;
        }

        boolean allowed;
        try {
            allowed = slidingWindowAllow("security:rate:" + group + ":" + clientIp, limit);
            if (allowed) {
                // 已登录请求叠加账号维度限流，防止攻击者切换代理 IP 池绕过单 IP 配额
                Long userId = RiskPrincipalResolver.resolveUserId(request);
                if (userId != null) {
                    allowed = slidingWindowAllow("security:rate:" + group + ":user:" + userId, limit);
                }
            }
        } catch (Exception e) {
            // 限流存储故障时优先保证可用性，与 AntiBotGateFilter 的 fail-open 策略保持一致
            log.warn("应用层限流读取失败，按放行处理: ip={}, group={}, reason={}",
                    clientIp, group, e.getMessage());
            allowed = true;
        }

        if (!allowed) {
            reportRateLimitRisk(request, clientIp, normalizedUri, group, limit);
            errorResponseWriter.write(response, 429, "请求过于频繁，请稍后再试");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean safeIsWhitelisted(String clientIp) {
        try {
            return riskScoringApi.isIpWhitelisted(clientIp);
        } catch (Exception e) {
            return false;
        }
    }

    /** 触发 429 限流时按冷却策略联动风控记分，使 CC 高频请求在风控大盘可见并可自动升级封禁 */
    private void reportRateLimitRisk(HttpServletRequest request, String clientIp,
                                     String normalizedUri, String group, int limit) {
        if (riskScoringApi == null) {
            return;
        }
        try {
            String cdKey = RATE_LIMIT_RISK_CD_PREFIX + group + ":" + clientIp;
            var ops = stringRedisTemplate.opsForValue();
            Boolean acquired = ops == null ? Boolean.TRUE
                    : ops.setIfAbsent(cdKey, "1", RATE_LIMIT_RISK_COOLDOWN_SECONDS, TimeUnit.SECONDS);
            if (!Boolean.FALSE.equals(acquired)) {
                RiskPrincipal subject = RiskPrincipalResolver.resolve(request);
                riskScoringApi.addRisk(subject, 15, "RATE_LIMIT", "BLOCKED",
                        normalizedUri, request.getMethod(), request.getHeader("User-Agent"),
                        "触发应用层滑动窗口限流（分组=" + group + "，阈值=" + limit + " 次/分钟）");
            }
        } catch (Exception e) {
            log.debug("记录限流风险分失败: ip={}, group={}, error={}", clientIp, group, e.getMessage());
        }
    }

    private String resolveGroup(String uri) {
        if (uri.startsWith("/api/auth/")) {
            return "auth";
        }
        if (uri.startsWith("/api/storage/files/")) {
            return "files";
        }
        return "api";
    }

    private int resolveLimit(String group) {
        return switch (group) {
            case "auth" -> dynamicConfigProvider.getAuthPerIpMinute();
            case "files" -> dynamicConfigProvider.getFilesPerIpMinute();
            default -> dynamicConfigProvider.getApiPerIpMinute();
        };
    }

    private boolean slidingWindowAllow(String key, int limit) {
        long now = System.currentTimeMillis();
        long cutoff = now - WINDOW_SECONDS * 1000L;
        Long count = stringRedisTemplate.execute(
                SLIDING_WINDOW_SCRIPT,
                List.of(key),
                String.valueOf(now),
                String.valueOf(cutoff),
                UUID.randomUUID().toString(),
                String.valueOf(WINDOW_SECONDS + 60),
                String.valueOf(limit));
        // 脚本返回 null 说明 Redis 侧未返回计数（极少见），按放行处理避免误伤正常用户
        return count == null || count <= limit;
    }
}
