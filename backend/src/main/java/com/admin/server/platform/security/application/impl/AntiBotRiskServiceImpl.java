package com.admin.server.platform.security.application.impl;
import lombok.RequiredArgsConstructor;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.util.StrUtil;
import com.admin.server.common.util.ClientIpUtils;
import com.admin.server.platform.security.api.RiskSubjectVO;
import com.admin.server.platform.security.infrastructure.persistence.po.SecurityEventDO;
import com.admin.server.platform.config.api.SecurityConfigPort;
import com.admin.server.platform.security.application.AntiBotRiskService;
import com.admin.server.platform.security.application.RiskAlertNotifier;
import com.admin.server.platform.security.application.RiskLevel;
import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.framework.security.core.service.SessionKeyManager;
import com.admin.server.framework.websocket.MessageWebSocketHandler;
import com.admin.server.platform.security.application.RiskSubjectPage;
import com.admin.server.platform.security.application.SecurityEventService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBucket;
import org.redisson.api.RKeys;
import org.redisson.api.RScoredSortedSet;
import org.redisson.api.RScript;
import org.redisson.api.RedissonClient;
import org.redisson.api.options.KeysScanOptions;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.admin.server.platform.security.application.port.SecurityUserPort;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 行为风控与反爬防御核心服务实现。
 *
 * <p>风险分使用 Redis Hash 做「分桶计数」的滑动窗口：每个主体一个 Hash，
 * 字段 {@code s<桶号>} 记录该时间桶内的分值之和，{@code c<桶号>} 记录事件数，{@code last} 记录最近事件时间。
 * 桶宽 = 窗口 / 6，限定在 1～10 分钟之间，读取时只汇总窗口内的桶，过期桶在读写时顺带清除，
 * 因此分数会随攻击行为停止而自然回落，不需要额外的衰减任务。</p>
 *
 * <p>为什么不再用「每个事件一个成员」的有序集合：高频攻击下窗口内会堆积上万成员，
 * 每次记分与查询都要把全部成员传回应用端累加，攻击量越大单请求成本越高。
 * 分桶后单主体 Hash 最多约 2×(窗口/桶宽) 个字段（窗口 1440 分钟时 ≤ 290），成本与攻击量无关，
 * 求和在 Redis 端的 Lua 脚本内完成，一次往返。</p>
 *
 * <p>精度说明：窗口按桶对齐，实际统计范围为「最近 窗口-桶宽 ～ 窗口」，宁可略微少算也不多算，避免误封。</p>
 */
@Slf4j
@Service
public class AntiBotRiskServiceImpl implements AntiBotRiskService {

    /** 风险分窗口前缀（Hash，分桶计数）。与旧版有序集合前缀 security:risk:z: 区分，避免类型冲突 */
    private static final String RISK_WINDOW_PREFIX = "security:risk:h:";

    /** 活跃风险主体索引（ZSET，score=最近事件毫秒时间戳），彻底替代全库 SCAN */
    static final String RISK_ACTIVE_INDEX_KEY = "security:risk:idx:active";

    /** 已封禁主体索引（ZSET，score=封禁到期毫秒时间戳，永久封禁取 Long.MAX_VALUE），彻底防止 SCAN_LIMIT 截断导致幽灵封禁 */
    static final String RISK_BLOCKED_INDEX_KEY = "security:risk:idx:blocked";

    /** 登录用户主体最近关联 IP 缓存前缀，供风控风险主体页展示来源 IP */
    static final String RISK_LAST_IP_PREFIX = "security:risk:lastip:";

    /** 告警去重键前缀：同一主体 + 同一事件类型 + 同一等级在去重时间内只推送一次 */
    private static final String ALERT_DEDUP_PREFIX = "security:risk:cd:alert:";

    /** 告警去重时间（秒） */
    private static final int ALERT_DEDUP_SECONDS = 300;

    /** 分桶最小宽度（毫秒） */
    private static final long MIN_BUCKET_MILLIS = 60_000L;

    /** 分桶最大宽度（毫秒） */
    private static final long MAX_BUCKET_MILLIS = 600_000L;

    /** 窗口被切分的桶数 */
    private static final int BUCKETS_PER_WINDOW = 6;

    /**
     * 记分与汇总脚本（原子执行）。
     *
     * <p>KEYS[1] 主体 Hash；ARGV：当前桶号、窗口内最小桶号、增量、Hash 过期毫秒、当前毫秒时间戳。
     * 返回 {窗口内总分, 窗口内事件数, 最近事件时间}。</p>
     */
    private static final String WINDOW_SCRIPT = """
            local delta = tonumber(ARGV[3])
            if delta > 0 then
              redis.call('HINCRBY', KEYS[1], 's' .. ARGV[1], delta)
              redis.call('HINCRBY', KEYS[1], 'c' .. ARGV[1], 1)
              redis.call('HSET', KEYS[1], 'last', ARGV[5])
              redis.call('PEXPIRE', KEYS[1], ARGV[4])
            end
            local minBucket = tonumber(ARGV[2])
            local all = redis.call('HGETALL', KEYS[1])
            local sum = 0
            local cnt = 0
            for i = 1, #all, 2 do
              local field = all[i]
              local kind = string.sub(field, 1, 1)
              if kind == 's' or kind == 'c' then
                local bucket = tonumber(string.sub(field, 2))
                if bucket == nil or bucket < minBucket then
                  redis.call('HDEL', KEYS[1], field)
                elseif kind == 's' then
                  sum = sum + tonumber(all[i + 1])
                else
                  cnt = cnt + tonumber(all[i + 1])
                end
              end
            end
            if cnt == 0 then
              redis.call('DEL', KEYS[1])
              return {0, 0, 0}
            end
            local last = tonumber(redis.call('HGET', KEYS[1], 'last') or '0')
            return {sum, cnt, last}
            """;

    /** 窗口统计结果 */
    private record WindowStat(int score, int count, long lastTime) {
        static final WindowStat EMPTY = new WindowStat(0, 0, 0L);
    }

    /** 封禁标记前缀，value 为封禁原因 */
    private static final String BLOCK_PREFIX = "security:risk:block:";

    /** 挑战通过后的豁免前缀 */
    private static final String CHALLENGE_PASS_PREFIX = "security:risk:pass:";

    /** 单次扫描的最大主体数量，防止 Redis 键空间异常时拖慢管理接口 */
    private static final int SCAN_LIMIT = 1000;

    /**
     * 自动化爬虫、漏洞扫描器与探测工具的 User-Agent 特征指纹库。
     *
     * <p>优先于签名校验执行，因此在任何放行路径上都能生效。</p>
     */
    private static final List<String> BLOCKED_USER_AGENTS = List.of(
            "python-requests",
            "curl/",
            "wget/",
            "scrapy/",
            "go-http-client",
            "aiohttp/",
            "httpx/",
            "libwww-perl",
            "headlesschrome",
            "phantomjs",
            "selenium",
            "puppeteer",
            "playwright",
            "sqlmap",
            "nikto",
            "nmap",
            "masscan",
            "zgrab",
            "gobuster",
            "ffuf",
            "wfuzz",
            "dirbuster",
            "dirsearch",
            "feroxbuster",
            "nuclei",
            "xray",
            "hydra",
            "zmap",
            "katana",
            "acunetix",
            "nessus",
            "w3af",
            "appscan"
    );

    private final RedissonClient redissonClient;

    private final SecurityEventService securityEventService;

    private final SecurityConfigPort securityConfigPort;

    private final RiskAlertNotifier riskAlertNotifier;

    private final SecurityUserPort securityUserPort;

    private final ObjectProvider<SessionKeyManager> sessionKeyManagerProvider;

    private final ObjectProvider<MessageWebSocketHandler> webSocketHandlerProvider;

    @Autowired
    public AntiBotRiskServiceImpl(RedissonClient redissonClient,
                                  SecurityEventService securityEventService,
                                  SecurityConfigPort securityConfigPort,
                                  RiskAlertNotifier riskAlertNotifier,
                                  SecurityUserPort securityUserPort,
                                  ObjectProvider<SessionKeyManager> sessionKeyManagerProvider,
                                  ObjectProvider<MessageWebSocketHandler> webSocketHandlerProvider) {
        this.redissonClient = redissonClient;
        this.securityEventService = securityEventService;
        this.securityConfigPort = securityConfigPort;
        this.riskAlertNotifier = riskAlertNotifier;
        this.securityUserPort = securityUserPort;
        // 保存 Provider 在 forceLogout 时延迟解析，避免与 MessageWebSocketHandler / 过滤器链形成构造器循环依赖
        this.sessionKeyManagerProvider = sessionKeyManagerProvider;
        this.webSocketHandlerProvider = webSocketHandlerProvider;
    }

    /** 兼容既有 5 参单测构造器 */
    public AntiBotRiskServiceImpl(RedissonClient redissonClient,
                                  SecurityEventService securityEventService,
                                  SecurityConfigPort securityConfigPort,
                                  RiskAlertNotifier riskAlertNotifier,
                                  SecurityUserPort securityUserPort) {
        this(redissonClient, securityEventService, securityConfigPort, riskAlertNotifier,
                securityUserPort, null, null);
    }

    // ---------------------------------------------------------------- 计分

    @Override
    public int addRisk(String principal, String ip, int delta, String eventType, String action,
                       String uri, String method, String userAgent, String reason) {
        return addRisk(RiskPrincipal.normalize(principal, ip), delta, eventType, action,
                uri, method, userAgent, reason);
    }

    @Override
    public int addRisk(RiskPrincipal subject, int delta, String eventType, String action,
                       String uri, String method, String userAgent, String reason) {
        if (subject == null) {
            return 0;
        }
        if (!securityConfigPort.isRiskEnabled()) {
            return getRiskScore(subject.key());
        }
        // IP 维度命中白名单时免计分与自动封禁（办公网出口、监控探针、支付回调网关等）
        if (!subject.isUser() && isIpWhitelisted(subject.ip())) {
            return 0;
        }

        int windowMinutes = securityConfigPort.getRiskWindowMinutes();
        int total = touchScore(subject, delta, windowMinutes).score();

        int warnScore = securityConfigPort.getRiskWarnScore();
        int challengeScore = securityConfigPort.getRiskChallengeScore();
        int blockScore = securityConfigPort.getRiskBlockScore();
        int banScore = securityConfigPort.getRiskBanScore();

        // 记录主体最近来源 IP，方便「风险主体」视图直接回显账号主体的关联 IP
        if (subject.isUser() && StrUtil.isNotBlank(subject.ip())) {
            saveLastIp(subject.key(), subject.ip(), windowMinutes);
        }

        // 登录主体额外给 IP 记一半分：既保留「换 IP 也逃不掉账号维度」的能力，
        // 又能防止同 IP 多小号轮番刷分永远不触发 IP 自动封禁；白名单 IP 不连带计分与封禁。
        if (subject.isUser() && StrUtil.isNotBlank(subject.ip()) && delta > 0
                && !isIpWhitelisted(subject.ip())) {
            RiskPrincipal ipSubject = RiskPrincipal.ofIp(subject.ip());
            int ipTotal = touchScore(ipSubject, Math.max(1, delta / 2), windowMinutes).score();
            if (ipTotal >= blockScore && !isBlocked(ipSubject)) {
                boolean ipBan = ipTotal >= banScore;
                long ipBlockSecs = ipBan ? securityConfigPort.getRiskBanSeconds()
                        : securityConfigPort.getRiskBlockSeconds();
                String ipReason = "同 IP 多账号/持续异常累计风险分达 " + ipTotal + "，触发自动" + (ipBan ? "封禁" : "临时封禁");
                blockPrincipal(ipSubject.key(), ipBlockSecs, ipReason);
                persistEvent(ipSubject, 0, "RISK_BLOCK", "FORBIDDEN", uri, method, userAgent, ipReason, ipTotal);
                RiskLevel ipLevel = ipBan ? RiskLevel.BAN : RiskLevel.BLOCK;
                if (acquireAlertSlot("RISK_BLOCK", ipSubject.key(), ipLevel)) {
                    riskAlertNotifier.notify("RISK_BLOCK", ipSubject.key(), ipLevel.getText(), ipTotal,
                            "FORBIDDEN", ipReason, uri, StrUtil.blankToDefault(ipSubject.ip(), ""));
                }
            }
        }

        RiskLevel level = RiskLevel.of(total, securityConfigPort.getRiskNoticeScore(),
                warnScore, challengeScore, blockScore, banScore);

        String effectiveAction = StrUtil.blankToDefault(action, "WARNING");
        boolean explicitForbidden = "FORBIDDEN".equalsIgnoreCase(action);
        boolean explicitBlocked = "BLOCKED".equalsIgnoreCase(action);
        if (total >= banScore) {
            String blockReason = "风险分达 " + total + "，触发自动封禁";
            boolean blockIpToo = !isIpWhitelisted(subject.ip());
            applyBlock(subject, securityConfigPort.getRiskBanSeconds(), blockReason, blockIpToo);
            effectiveAction = "FORBIDDEN";
        } else if (total >= blockScore) {
            String blockReason = "风险分达 " + total + "，触发自动临时封禁";
            applyBlock(subject, securityConfigPort.getRiskBlockSeconds(), blockReason, false);
            effectiveAction = "FORBIDDEN";
        } else if (total >= challengeScore && !explicitForbidden && !explicitBlocked) {
            // 已直接 403 阻断的请求保持 BLOCKED 语义，不误改写成 CHALLENGE 导致大盘统计失真
            effectiveAction = "CHALLENGE";
        } else if (total >= warnScore && !explicitForbidden && !explicitBlocked) {
            effectiveAction = "WARNING";
        }

        persistEvent(subject, delta, eventType, effectiveAction, uri, method, userAgent, reason, total);

        // 与后台配置提示一致：警告、挑战、封禁均按去重策略推送 Webhook 告警
        boolean needAlert = "FORBIDDEN".equals(effectiveAction)
                || level.getCode() >= RiskLevel.WARNING.getCode();
        // 告警必须去重：签名失败、重放等事件每次都会触达这里，攻击者每秒几十次请求
        // 不能变成每秒几十条 webhook。同一主体 + 事件类型 + 等级在去重期内只推一次，等级升级仍会再推。
        if (needAlert && acquireAlertSlot(eventType, subject.key(), level)) {
            riskAlertNotifier.notify(eventType, subject.key(), level.getText(), total,
                    effectiveAction, reason, uri, StrUtil.blankToDefault(subject.ip(), ""));
        }
        return total;
    }

    /**
     * 累加一次风险事件，返回窗口内的统计结果；Redis 异常时返回空统计（fail-open）。
     */
    private WindowStat touchScore(RiskPrincipal subject, int delta, int windowMinutes) {
        try {
            WindowStat stat = evalWindow(subject.key(), delta, windowMinutes);
            if (delta > 0 && stat.score() > 0) {
                addToIndex(RISK_ACTIVE_INDEX_KEY, subject.key(), System.currentTimeMillis());
            }
            return stat;
        } catch (Exception e) {
            log.warn("风险分写入失败: principal={}, error={}", subject.key(), e.getMessage());
            return WindowStat.EMPTY;
        }
    }

    /**
     * 在 Redis 端原子完成「累加 + 清理过期桶 + 汇总」，delta 为 0 时只读取。
     */
    private WindowStat evalWindow(String principalKey, int delta, int windowMinutes) {
        long now = System.currentTimeMillis();
        long windowMillis = windowMinutes * 60_000L;
        long bucketMillis = bucketMillis(windowMinutes);
        long currentBucket = now / bucketMillis;
        // 只统计整桶落在窗口内的部分，偏保守，避免误封
        long minBucket = (now - windowMillis) / bucketMillis + 1;
        long ttlMillis = windowMillis + 30 * 60_000L;

        List<Object> result = redissonClient.getScript(StringCodec.INSTANCE).eval(
                RScript.Mode.READ_WRITE, WINDOW_SCRIPT, RScript.ReturnType.MULTI,
                Collections.singletonList((Object) (RISK_WINDOW_PREFIX + principalKey)),
                currentBucket, minBucket, delta, ttlMillis, now);
        if (result == null || result.size() < 3) {
            return WindowStat.EMPTY;
        }
        return new WindowStat(toInt(result.get(0)), toInt(result.get(1)), toLong(result.get(2)));
    }

    /** 桶宽 = 窗口 / 6，限定在 1～10 分钟之间 */
    private long bucketMillis(int windowMinutes) {
        long raw = windowMinutes * 60_000L / BUCKETS_PER_WINDOW;
        return Math.max(MIN_BUCKET_MILLIS, Math.min(MAX_BUCKET_MILLIS, raw));
    }

    /** 兼容 Number 与可解析字符串：不同编解码器可能把 Lua 整数返回成字符串，解析失败绝不能静默吞成 0 */
    private int toInt(Object value) {
        return (int) Math.min(Integer.MAX_VALUE, toLong(value));
    }

    private long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof CharSequence text) {
            try {
                return Long.parseLong(text.toString().trim());
            } catch (NumberFormatException e) {
                log.warn("风险分脚本返回值无法解析: value={}", value);
            }
        } else if (value != null) {
            log.warn("风险分脚本返回了未预期的类型: type={}", value.getClass().getName());
        }
        return 0L;
    }

    /**
     * 告警去重：返回 true 表示本次允许推送。Redis 异常时不推送，宁可漏一条也不能放大成告警风暴。
     */
    private boolean acquireAlertSlot(String eventType, String principalKey, RiskLevel level) {
        try {
            return redissonClient.getBucket(ALERT_DEDUP_PREFIX + eventType + ":" + principalKey + ":" + level.getCode())
                    .setIfAbsent("1", Duration.ofSeconds(ALERT_DEDUP_SECONDS));
        } catch (Exception e) {
            log.debug("告警去重键写入失败，跳过本次推送: principal={}, error={}", principalKey, e.getMessage());
            return false;
        }
    }
    // ---------------------------------------------------------------- 查询

    @Override
    public int getRiskScore(String principal) {
        RiskPrincipal subject = RiskPrincipal.normalize(principal, null);
        return scoreOf(subject.key());
    }

    @Override
    public RiskLevel getRiskLevel(String principal) {
        return levelOf(getRiskScore(principal));
    }

    private RiskLevel levelOf(int score) {
        return RiskLevel.of(score,
                securityConfigPort.getRiskNoticeScore(),
                securityConfigPort.getRiskWarnScore(),
                securityConfigPort.getRiskChallengeScore(),
                securityConfigPort.getRiskBlockScore(),
                securityConfigPort.getRiskBanScore());
    }

    private int scoreOf(String principalKey) {
        try {
            return evalWindow(principalKey, 0, securityConfigPort.getRiskWindowMinutes()).score();
        } catch (Exception e) {
            log.debug("风险分读取失败: principal={}, error={}", principalKey, e.getMessage());
            return 0;
        }
    }
    // ---------------------------------------------------------------- 封禁

    @Override
    public boolean isBlocked(String ip) {
        RiskPrincipal subject = RiskPrincipal.normalize(ip, ip);
        if (isBlocked(subject)) {
            return true;
        }
        // 兼容升级前写入的裸 IP 封禁键，避免上线瞬间把正在封禁的攻击者放出来
        if (StrUtil.isNotBlank(ip)) {
            try {
                return redissonClient.getBucket(BLOCK_PREFIX + ip.trim()).isExists();
            } catch (Exception ignored) {
                return false;
            }
        }
        return false;
    }

    @Override
    public boolean isBlocked(RiskPrincipal subject) {
        if (subject == null || StrUtil.isBlank(subject.key())) {
            return false;
        }
        try {
            return redissonClient.getBucket(BLOCK_PREFIX + subject.key()).isExists();
        } catch (Exception e) {
            // 风控存储故障时按放行处理，优先保证站点可用
            log.warn("读取封禁状态失败: principal={}, error={}", subject.key(), e.getMessage());
            return false;
        }
    }

    @Override
    public void blockPrincipal(String principal, long durationSeconds, String reason) {
        if (StrUtil.isBlank(principal)) {
            return;
        }
        RiskPrincipal subject = RiskPrincipal.normalize(principal, principal);
        long seconds = Math.max(60, durationSeconds);
        try {
            RBucket<String> bucket = redissonClient.getBucket(BLOCK_PREFIX + subject.key());
            // 只延长、不缩短：remainTimeToLive 为 -1 表示永久，-2 表示不存在。
            // 先读后写存在极小的并发窗口，最坏结果是少延长一次，不会造成误放行。
            long remainMillis = bucket.remainTimeToLive();
            if (remainMillis == -1L || remainMillis > seconds * 1000L) {
                log.info("已有更长的封禁，保持不变: principal={}, remainSeconds={}, requestSeconds={}",
                        subject.key(), remainMillis < 0 ? -1 : remainMillis / 1000, seconds);
                return;
            }
            bucket.set(StrUtil.blankToDefault(reason, "网络环境异常被系统风控封禁"),
                    Duration.ofSeconds(seconds));
            addToIndex(RISK_BLOCKED_INDEX_KEY, subject.key(),
                    System.currentTimeMillis() + seconds * 1000L);
            log.warn("风险主体已被封禁: principal={}, durationSeconds={}, reason={}",
                    subject.key(), seconds, reason);
            // 手动或自动封禁账号主体时均立即强制下线，防止存量 Token 与 WS 长连接继续使用
            if (subject.isUser()) {
                forceLogout(subject.userId());
            }
        } catch (Exception e) {
            log.error("封禁写入失败: principal={}, error={}", subject.key(), e.getMessage());
        }
    }

    @Override
    public void unblockPrincipal(String principal, boolean resetRisk) {
        if (StrUtil.isBlank(principal)) {
            return;
        }
        RiskPrincipal subject = RiskPrincipal.normalize(principal, principal);
        try {
            redissonClient.getBucket(BLOCK_PREFIX + subject.key()).delete();
            // 清掉可能残留的裸 IP 封禁键
            redissonClient.getBucket(BLOCK_PREFIX + principal.trim()).delete();
            removeFromIndex(RISK_BLOCKED_INDEX_KEY, subject.key());
            if (resetRisk) {
                redissonClient.getKeys().delete(RISK_WINDOW_PREFIX + subject.key());
                removeFromIndex(RISK_ACTIVE_INDEX_KEY, subject.key());
            }
            log.info("风险主体已解封: principal={}, resetRisk={}", subject.key(), resetRisk);
        } catch (Exception e) {
            log.error("解封失败: principal={}, error={}", subject.key(), e.getMessage());
        }
    }

    /**
     * 执行封禁：账号主体同时踢下线；只有最高档才连带封 IP。
     *
     * <p>账号级封禁由登录过滤器拦截，不默认连带封 IP，
     * 避免一个同事的异常操作把整个办公网出口封掉。</p>
     */
    private void applyBlock(RiskPrincipal subject, long seconds, String reason, boolean blockIpToo) {
        blockPrincipal(subject.key(), seconds, reason);
        if (!subject.isUser()) {
            return;
        }
        forceLogout(subject.userId());
        if (blockIpToo && StrUtil.isNotBlank(subject.ip())) {
            blockPrincipal(subject.ip(), seconds, reason);
        }
    }

    private void forceLogout(Long userId) {
        if (userId == null) {
            return;
        }
        try {
            StpUtil.logout(userId);
        } catch (Exception e) {
            log.debug("风险账号 Sa-Token 下线异常: userId={}, error={}", userId, e.getMessage());
        }
        try {
            SessionKeyManager sessionKeyManager = sessionKeyManagerProvider != null
                    ? sessionKeyManagerProvider.getIfAvailable() : null;
            if (sessionKeyManager != null) {
                sessionKeyManager.revokeAllByUser(userId);
            }
        } catch (Exception e) {
            log.debug("风险账号吊销会话密钥失败: userId={}, error={}", userId, e.getMessage());
        }
        try {
            MessageWebSocketHandler messageWebSocketHandler = webSocketHandlerProvider != null
                    ? webSocketHandlerProvider.getIfAvailable() : null;
            if (messageWebSocketHandler != null) {
                messageWebSocketHandler.closeUserSessions(userId, "账号已被安全风控限制");
            }
        } catch (Exception e) {
            log.debug("风险账号关闭 WebSocket 连接失败: userId={}, error={}", userId, e.getMessage());
        }
        log.warn("风险账号已强制下线并回收会话与长连接: userId={}", userId);
    }

    // ---------------------------------------------------------------- 列表

    @Override
    public List<RiskSubjectVO> getActiveRiskList() {
        return collectSubjects(null);
    }

    @Override
    public RiskSubjectPage getRiskSubjectPage(int pageNo, int pageSize, String keyword,
                                               Integer level, Boolean blocked) {
        int safePageNo = Math.max(1, pageNo);
        int safePageSize = Math.max(1, Math.min(pageSize, 200));
        List<RiskSubjectVO> all = collectSubjects(keyword);
        List<RiskSubjectVO> filtered = new ArrayList<>(all.size());
        for (RiskSubjectVO vo : all) {
            if (level != null && !level.equals(vo.getRiskLevel())) {
                continue;
            }
            if (blocked != null && !blocked.equals(vo.getBlocked())) {
                continue;
            }
            filtered.add(vo);
        }
        int total = filtered.size();
        int from = (safePageNo - 1) * safePageSize;
        List<RiskSubjectVO> records;
        if (from >= total) {
            records = List.of();
        } else {
            records = filtered.subList(from, Math.min(from + safePageSize, total));
        }
        return new RiskSubjectPage(records, total, safePageNo, safePageSize);
    }

    private List<RiskSubjectVO> collectSubjects(String keyword) {
        List<RiskSubjectVO> list = new ArrayList<>();
        int windowMinutes = securityConfigPort.getRiskWindowMinutes();
        String lowerKeyword = StrUtil.isBlank(keyword) ? null : keyword.trim().toLowerCase();

        // 优先从维护的两个有序集合索引读取主体（先读封禁索引，再读活跃积分索引），
        // 彻底避免全库 SCAN 的 O(N) 瓶颈以及窗口键写满 SCAN_LIMIT 后把真正封禁主体截断的漏洞。
        Set<String> candidateKeys = new LinkedHashSet<>();
        Set<String> indexedBlocked = readIndexMembers(RISK_BLOCKED_INDEX_KEY);
        Set<String> indexedActive = readIndexMembers(RISK_ACTIVE_INDEX_KEY);
        for (String key : indexedBlocked) {
            if (candidateKeys.size() >= SCAN_LIMIT) {
                break;
            }
            candidateKeys.add(RiskPrincipal.normalize(key, key).key());
        }
        for (String key : indexedActive) {
            if (candidateKeys.size() >= SCAN_LIMIT) {
                break;
            }
            candidateKeys.add(RiskPrincipal.normalize(key, key).key());
        }

        // 平滑过渡与兜底：若索引暂为空或名额充足，补扫封禁键（封禁键绝对优先于窗口键）再补扫窗口键
        if (candidateKeys.size() < SCAN_LIMIT) {
            RKeys rkeys = redissonClient.getKeys();
            if (rkeys != null) {
                Iterable<String> blockKeys = rkeys.getKeys(KeysScanOptions.defaults()
                        .pattern(BLOCK_PREFIX + "*"));
                if (blockKeys != null) {
                    for (String name : blockKeys) {
                        if (candidateKeys.size() >= SCAN_LIMIT) {
                            break;
                        }
                        if (StrUtil.isBlank(name) || name.length() <= BLOCK_PREFIX.length()) {
                            continue;
                        }
                        String rawKey = name.substring(BLOCK_PREFIX.length());
                        candidateKeys.add(RiskPrincipal.normalize(rawKey, rawKey).key());
                    }
                }
                Iterable<String> windowKeys = rkeys.getKeys(KeysScanOptions.defaults()
                        .pattern(RISK_WINDOW_PREFIX + "*"));
                if (windowKeys != null) {
                    for (String name : windowKeys) {
                        if (candidateKeys.size() >= SCAN_LIMIT) {
                            break;
                        }
                        if (StrUtil.isBlank(name) || name.length() <= RISK_WINDOW_PREFIX.length()) {
                            continue;
                        }
                        String rawKey = name.substring(RISK_WINDOW_PREFIX.length());
                        candidateKeys.add(RiskPrincipal.normalize(rawKey, rawKey).key());
                    }
                }
            }
        }

        for (String principalKey : candidateKeys) {
            try {
                WindowStat stat = evalWindow(principalKey, 0, windowMinutes);
                RiskSubjectVO vo = buildSubjectVO(principalKey, stat);
                if (vo.getRiskScore() > 0 || Boolean.TRUE.equals(vo.getBlocked())) {
                    list.add(vo);
                    if (Boolean.TRUE.equals(vo.getBlocked()) && !indexedBlocked.contains(principalKey)) {
                        addToIndex(RISK_BLOCKED_INDEX_KEY, principalKey,
                                System.currentTimeMillis() + vo.getRemainingSeconds() * 1000L);
                    }
                } else {
                    // 惰性清理：窗口分归零且已解封的主体从索引剔除，保持索引轻量准确
                    if (indexedActive.contains(principalKey)) {
                        removeFromIndex(RISK_ACTIVE_INDEX_KEY, principalKey);
                    }
                    if (indexedBlocked.contains(principalKey)) {
                        removeFromIndex(RISK_BLOCKED_INDEX_KEY, principalKey);
                    }
                }
            } catch (Exception e) {
                log.debug("读取风险主体失败: key={}, error={}", principalKey, e.getMessage());
            }
        }

        // 批量回填登录用户的账号名与昵称
        populateUserInfos(list);

        // 关键词过滤：支持用户名、昵称、主体 Key、用户ID、IP
        if (lowerKeyword != null) {
            list = list.stream().filter(vo -> {
                if (vo.getPrincipal() != null && vo.getPrincipal().toLowerCase().contains(lowerKeyword)) {
                    return true;
                }
                if (vo.getUsername() != null && vo.getUsername().toLowerCase().contains(lowerKeyword)) {
                    return true;
                }
                if (vo.getNickname() != null && vo.getNickname().toLowerCase().contains(lowerKeyword)) {
                    return true;
                }
                if (vo.getPrincipalId() != null && vo.getPrincipalId().toLowerCase().contains(lowerKeyword)) {
                    return true;
                }
                if (vo.getIpaddr() != null && vo.getIpaddr().toLowerCase().contains(lowerKeyword)) {
                    return true;
                }
                return false;
            }).collect(Collectors.toCollection(ArrayList::new));
        }

        // 封禁主体优先展示，其内部按风险分倒序排列
        list.sort(Comparator.comparing((RiskSubjectVO vo) -> Boolean.TRUE.equals(vo.getBlocked()) ? 0 : 1)
                .thenComparing(RiskSubjectVO::getRiskScore,
                        Comparator.nullsLast(Comparator.<Integer>reverseOrder())));
        return list;
    }

    private void populateUserInfos(List<RiskSubjectVO> list) {
        if (list == null || list.isEmpty() || securityUserPort == null) {
            return;
        }
        Set<Long> userIds = list.stream()
                .filter(vo -> RiskPrincipal.TYPE_USER.equals(vo.getPrincipalType()))
                .map(RiskSubjectVO::getPrincipalId)
                .map(this::parseLong)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (userIds.isEmpty()) {
            return;
        }
        try {
            Map<Long, SecurityUserPort.UserInfo> userMap = securityUserPort.getUsers(userIds);
            if (userMap == null || userMap.isEmpty()) {
                return;
            }
            for (RiskSubjectVO vo : list) {
                if (RiskPrincipal.TYPE_USER.equals(vo.getPrincipalType())) {
                    Long uid = parseLong(vo.getPrincipalId());
                    if (uid != null) {
                        SecurityUserPort.UserInfo user = userMap.get(uid);
                        if (user != null) {
                            vo.setUsername(user.username());
                            vo.setNickname(user.nickname());
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.warn("批量填充风险主体用户信息异常: error={}", e.getMessage());
        }
    }

    private RiskSubjectVO buildSubjectVO(String principalKey, WindowStat stat) {
        int score = stat.score();
        long latest = stat.lastTime();
        RiskSubjectVO vo = new RiskSubjectVO();
        vo.setPrincipal(principalKey);
        vo.setPrincipalType(principalKey.startsWith(RiskPrincipal.TYPE_USER + ":")
                ? RiskPrincipal.TYPE_USER : RiskPrincipal.TYPE_IP);
        vo.setPrincipalId(principalKey.substring(principalKey.indexOf(':') + 1));
        vo.setRiskScore(score);
        RiskLevel level = levelOf(score);
        vo.setRiskLevel(level.getCode());
        vo.setRiskLevelText(level.getText());
        vo.setEventCount(stat.count());
        if (latest > 0) {
            vo.setLastEventTime(LocalDateTime.ofInstant(Instant.ofEpochMilli(latest), ZoneId.systemDefault()));
        }

        RBucket<String> blockBucket = redissonClient.getBucket(BLOCK_PREFIX + principalKey);
        if (!blockBucket.isExists() && RiskPrincipal.TYPE_IP.equals(vo.getPrincipalType())
                && StrUtil.isNotBlank(vo.getPrincipalId())) {
            // 兼容旧版裸 IP 封禁键，确保升级过渡期内也能在列表正确展示与解封
            RBucket<String> legacyBucket = redissonClient.getBucket(BLOCK_PREFIX + vo.getPrincipalId());
            if (legacyBucket.isExists()) {
                blockBucket = legacyBucket;
            }
        }
        if (blockBucket.isExists()) {
            vo.setBlocked(true);
            long ttlMs = blockBucket.remainTimeToLive();
            vo.setRemainingSeconds(ttlMs > 0 ? ttlMs / 1000 : 0L);
            vo.setReason(blockBucket.get());
            // 手动拉黑或窗口分过期但仍在封禁期时，等级至少展示为临时封禁，避免列表显示「正常」造成误导
            if (vo.getRiskLevel() < RiskLevel.BLOCK.getCode()) {
                vo.setRiskLevel(RiskLevel.BLOCK.getCode());
                vo.setRiskLevelText("已封禁");
            }
        } else {
            vo.setBlocked(false);
            vo.setRemainingSeconds(0L);
        }
        if (RiskPrincipal.TYPE_USER.equals(vo.getPrincipalType())) {
            vo.setIpaddr(readLastIp(principalKey));
        } else {
            vo.setIpaddr(vo.getPrincipalId());
        }
        return vo;
    }

    private void saveLastIp(String principalKey, String ip, int windowMinutes) {
        try {
            RBucket<String> bucket = redissonClient.getBucket(RISK_LAST_IP_PREFIX + principalKey);
            if (bucket != null) {
                bucket.set(ip, Duration.ofMinutes(Math.max(60, windowMinutes)));
            }
        } catch (Exception ignored) {
        }
    }

    private String readLastIp(String principalKey) {
        try {
            RBucket<String> bucket = redissonClient.getBucket(RISK_LAST_IP_PREFIX + principalKey);
            return bucket != null ? bucket.get() : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private void addToIndex(String indexKey, String member, double score) {
        try {
            RScoredSortedSet<String> set = redissonClient.getScoredSortedSet(indexKey);
            if (set != null) {
                set.add(score, member);
            }
        } catch (Exception ignored) {
        }
    }

    private void removeFromIndex(String indexKey, String member) {
        try {
            RScoredSortedSet<String> set = redissonClient.getScoredSortedSet(indexKey);
            if (set != null) {
                set.remove(member);
            }
        } catch (Exception ignored) {
        }
    }

    private Set<String> readIndexMembers(String indexKey) {
        try {
            RScoredSortedSet<String> set = redissonClient.getScoredSortedSet(indexKey);
            if (set == null || set.isEmpty()) {
                return Collections.emptySet();
            }
            return new LinkedHashSet<>(set.valueRangeReversed(0, SCAN_LIMIT - 1));
        } catch (Exception e) {
            return Collections.emptySet();
        }
    }

    private Long parseLong(String raw) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public List<SecurityEventDO> getRecentEvents(String principal, int limit) {
        return securityEventService.getRecentByPrincipal(principal, limit);
    }

    // ---------------------------------------------------------------- 其它

    @Override
    public String matchBlockedUserAgent(String userAgent) {
        if (StrUtil.isBlank(userAgent)) {
            return null;
        }
        String lowerUa = userAgent.toLowerCase(Locale.ROOT);
        for (String sig : BLOCKED_USER_AGENTS) {
            if (lowerUa.contains(sig)) {
                return sig;
            }
        }
        // 叠加后台动态配置的自定义拦截 UA 关键字
        for (String customSig : parseListConfig(securityConfigPort.getRiskCustomUaKeywords())) {
            String lowerSig = customSig.toLowerCase(Locale.ROOT);
            if (!lowerSig.isEmpty() && lowerUa.contains(lowerSig)) {
                return customSig;
            }
        }
        return null;
    }

    @Override
    public boolean isIpWhitelisted(String ip) {
        if (StrUtil.isBlank(ip)) {
            return false;
        }
        List<String> rules = parseListConfig(securityConfigPort.getRiskIpWhitelist());
        return !rules.isEmpty() && ClientIpUtils.matchesAnyRule(ip, rules);
    }

    private List<String> parseListConfig(String raw) {
        if (StrUtil.isBlank(raw)) {
            return Collections.emptyList();
        }
        String[] parts = raw.split("[,;\\r\\n]+");
        List<String> items = new ArrayList<>(parts.length);
        for (String part : parts) {
            String clean = part.trim();
            if (!clean.isEmpty()) {
                items.add(clean);
            }
        }
        return items;
    }

    @Override
    public void recordManualAudit(String principal, String operatorIp, String eventType,
                                  String action, String uri, String userAgent, String reason) {
        // 操作账号主体（user:<id>）时，不得将管理员操作者的 IP 写入该账号主体的 ipaddr 列，
        // 否则按管理员 IP 检索事件时会误混入被封用户记录；操作者 IP 改在 reason 中留痕。
        RiskPrincipal subject = RiskPrincipal.normalize(principal, operatorIp);
        String eventIp = subject.isUser()
                ? "-"
                : StrUtil.blankToDefault(subject.ip(), subject.key());
        String fullReason = subject.isUser() && StrUtil.isNotBlank(operatorIp)
                ? StrUtil.nullToEmpty(reason) + " [操作IP: " + operatorIp + "]"
                : reason;
        int currentScore = scoreOf(subject.key());
        persistEvent(subject, eventIp, 0, eventType, action, uri, "POST", userAgent, fullReason, currentScore);
    }

    @Override
    public boolean isChallengeRequired(RiskPrincipal subject) {
        // 总开关关闭时历史风险分不再触发挑战，与「关闭即全部失效」保持一致
        if (!securityConfigPort.isRiskEnabled() || !securityConfigPort.isRiskChallengeEnabled() || subject == null) {
            return false;
        }
        if (!subject.isUser() && isIpWhitelisted(subject.ip())) {
            return false;
        }
        if (isBlocked(subject)) {
            return false;
        }
        try {
            // 已通过一次验证的主体给一个短豁免期，避免每个写请求都弹验证
            boolean passed = redissonClient.getBucket(CHALLENGE_PASS_PREFIX + subject.key()).isExists();
            if (passed) {
                return false;
            }
        } catch (Exception ignored) {
            return false;
        }
        RiskLevel level = levelOf(scoreOf(subject.key()));
        return level.getCode() >= RiskLevel.CHALLENGE.getCode();
    }

    /**
     * 标记主体已通过一次风控挑战，短时间内不再重复要求。
     */
    @Override
    public void markChallengePassed(RiskPrincipal subject) {
        if (subject == null) {
            return;
        }
        try {
            redissonClient.getBucket(CHALLENGE_PASS_PREFIX + subject.key())
                    .set("1", Duration.ofMinutes(10));
        } catch (Exception e) {
            log.debug("写入挑战豁免失败: principal={}, error={}", subject.key(), e.getMessage());
        }
    }

    private void persistEvent(RiskPrincipal subject, int delta, String eventType, String action,
                              String uri, String method, String userAgent, String reason, int total) {
        persistEvent(subject, StrUtil.blankToDefault(subject.ip(), subject.key()),
                delta, eventType, action, uri, method, userAgent, reason, total);
    }

    private void persistEvent(RiskPrincipal subject, String eventIp, int delta, String eventType, String action,
                              String uri, String method, String userAgent, String reason, int total) {
        try {
            SecurityEventDO event = new SecurityEventDO();
            // 严格按 sys_security_event 字段长度上限安全截断，防止超长路径/原因导致落库失败而审计隐身
            event.setEventType(StrUtil.sub(StrUtil.nullToEmpty(eventType), 0, 32));
            event.setPrincipal(StrUtil.sub(StrUtil.nullToEmpty(subject.key()), 0, 128));
            event.setIpaddr(StrUtil.sub(StrUtil.blankToDefault(eventIp, subject.key()), 0, 64));
            event.setRequestUri(StrUtil.sub(StrUtil.nullToEmpty(uri), 0, 255));
            event.setRequestMethod(StrUtil.sub(StrUtil.nullToEmpty(method), 0, 16));
            event.setUserAgent(StrUtil.sub(StrUtil.nullToEmpty(userAgent), 0, 500));
            event.setRiskDelta(delta);
            event.setTotalRiskScore(total);
            event.setAction(StrUtil.sub(StrUtil.nullToEmpty(action), 0, 32));
            event.setReason(StrUtil.sub(StrUtil.nullToEmpty(reason), 0, 255));
            event.setCreateTime(LocalDateTime.now());
            securityEventService.recordAsync(event);
        } catch (Exception e) {
            log.error("记录安全事件失败: principal={}, type={}", subject.key(), eventType, e);
        }
    }
}
