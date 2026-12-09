package com.admin.server.platform.security.application.impl;
import lombok.RequiredArgsConstructor;

import cn.hutool.core.util.StrUtil;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.framework.security.core.RiskPrincipal;
import com.admin.server.platform.config.api.SecurityConfigPort;
import com.admin.server.platform.security.api.RiskSubjectVO;
import com.admin.server.platform.security.api.SecurityEventVO;
import com.admin.server.platform.security.application.port.SecurityUserPort;
import com.admin.server.platform.security.infrastructure.persistence.po.SecurityEventDO;
import com.admin.server.platform.security.infrastructure.persistence.mapper.SecurityEventMapper;
import com.admin.server.platform.security.application.AntiBotRiskService;
import com.admin.server.platform.security.application.SecurityEventService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 安全事件审计日志服务实现
 */
@Slf4j
@Service
public class SecurityEventServiceImpl implements SecurityEventService {

    /**
     * 事件落库专用线程池：有界队列 + AbortPolicy。
     *
     * <p>不使用全局 @Async 池（CallerRunsPolicy）：队列打满后 insert 会落到请求线程上，
     * 攻击期间等于让每个请求自己写库。这里满了就丢弃并记日志，审计事件宁可少记也不能拖慢请求。</p>
     */
    private final AtomicInteger threadSeq = new AtomicInteger();
    private final ThreadPoolExecutor eventExecutor = new ThreadPoolExecutor(
            2, 4, 60L, TimeUnit.SECONDS, new ArrayBlockingQueue<>(2000),
            runnable -> {
                Thread thread = new Thread(runnable, "security-event-" + threadSeq.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            },
            new ThreadPoolExecutor.AbortPolicy());

    private final SecurityEventMapper securityEventMapper;

    private final AntiBotRiskService antiBotRiskService;

    private final SecurityConfigPort securityConfigPort;

    private final SecurityUserPort securityUserPort;

    public SecurityEventServiceImpl(SecurityEventMapper securityEventMapper,
                                    @Lazy AntiBotRiskService antiBotRiskService,
                                    SecurityConfigPort securityConfigPort,
                                    @Lazy SecurityUserPort securityUserPort) {
        this.securityEventMapper = securityEventMapper;
        this.antiBotRiskService = antiBotRiskService;
        this.securityConfigPort = securityConfigPort;
        this.securityUserPort = securityUserPort;
    }

    @Override
    public Page<SecurityEventVO> getPage(Integer pageNo, Integer pageSize, String ipaddr, String eventType, String action) {
        int safePageNo = pageNo == null || pageNo < 1 ? 1 : pageNo;
        int safePageSize = pageSize == null || pageSize < 1 ? 10 : Math.min(pageSize, 500);
        Page<SecurityEventDO> page = new Page<>(safePageNo, safePageSize);
        LambdaQueryWrapper<SecurityEventDO> wrapper = new LambdaQueryWrapper<>();
        if (StrUtil.isNotBlank(ipaddr)) {
            String keyword = ipaddr.trim();
            List<String> matchedUserPrincipals = resolveMatchedUserPrincipals(keyword);
            // 兼容按客户端 IP、风险主体（如 user:12 / ip:1.2.3.4）或用户名/昵称检索
            wrapper.and(w -> {
                w.like(SecurityEventDO::getIpaddr, keyword)
                        .or()
                        .like(SecurityEventDO::getPrincipal, keyword);
                if (!matchedUserPrincipals.isEmpty()) {
                    w.or().in(SecurityEventDO::getPrincipal, matchedUserPrincipals);
                }
            });
        }
        if (StrUtil.isNotBlank(eventType)) {
            wrapper.eq(SecurityEventDO::getEventType, eventType.trim());
        }
        if (StrUtil.isNotBlank(action)) {
            wrapper.eq(SecurityEventDO::getAction, action.trim());
        }
        wrapper.orderByDesc(SecurityEventDO::getCreateTime);
        Page<SecurityEventDO> doPage = securityEventMapper.selectPage(page, wrapper);

        Page<SecurityEventVO> voPage = new Page<>(doPage.getCurrent(), doPage.getSize(), doPage.getTotal());
        List<SecurityEventVO> records = BeanMappingUtils.copyListProperties(doPage.getRecords(), SecurityEventVO.class);
        populateUserInfos(records);
        voPage.setRecords(records);
        return voPage;
    }

    /**
     * 批量回填账号主体的用户名/昵称。
     *
     * <p>事件表只落 principal=user:{id}，不冗余用户名。回填失败时保留原始 ID，
     * 不能因为用户中心抖动导致安全审计列表整体不可用。</p>
     */
    private void populateUserInfos(List<SecurityEventVO> records) {
        if (records == null || records.isEmpty() || securityUserPort == null) {
            return;
        }
        Set<Long> userIds = new HashSet<>();
        for (SecurityEventVO vo : records) {
            Long uid = parseUserId(vo.getPrincipal());
            if (uid != null) {
                userIds.add(uid);
            }
        }
        if (userIds.isEmpty()) {
            return;
        }
        try {
            Map<Long, SecurityUserPort.UserInfo> userMap = securityUserPort.getUsers(userIds);
            if (userMap == null || userMap.isEmpty()) {
                return;
            }
            for (SecurityEventVO vo : records) {
                Long uid = parseUserId(vo.getPrincipal());
                SecurityUserPort.UserInfo user = uid == null ? null : userMap.get(uid);
                if (user != null) {
                    vo.setUsername(user.username());
                    vo.setNickname(user.nickname());
                }
            }
        } catch (Exception e) {
            log.warn("批量回填安全事件用户信息异常: error={}", e.getMessage());
        }
    }

    /** 根据关键字反查匹配的账号主体标识，最多取前 50 个避免 SQL IN 过长 */
    private List<String> resolveMatchedUserPrincipals(String keyword) {
        if (securityUserPort == null || StrUtil.isBlank(keyword)) {
            return List.of();
        }
        try {
            List<SecurityUserPort.UserInfo> matched = securityUserPort.searchUsersByKeyword(keyword);
            if (matched == null || matched.isEmpty()) {
                return List.of();
            }
            return matched.stream()
                    .filter(u -> u != null && u.id() != null && u.id() > 0)
                    .map(u -> RiskPrincipal.TYPE_USER + ":" + u.id())
                    .distinct()
                    .limit(50)
                    .toList();
        } catch (Exception e) {
            log.debug("安全事件检索反查用户名失败: keyword={}, error={}", keyword, e.getMessage());
            return List.of();
        }
    }

    /** 解析 user:{id} 形式的主体；非账号主体返回 null */
    private Long parseUserId(String principal) {
        if (StrUtil.isBlank(principal) || !principal.startsWith(RiskPrincipal.TYPE_USER + ":")) {
            return null;
        }
        try {
            long id = Long.parseLong(principal.substring(RiskPrincipal.TYPE_USER.length() + 1).trim());
            return id > 0 ? id : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public void recordAsync(SecurityEventDO event) {
        if (event == null) return;
        try {
            eventExecutor.execute(() -> insertEvent(event));
        } catch (RejectedExecutionException e) {
            log.warn("安全事件落库队列已满，已丢弃: ip={}, type={}", event.getIpaddr(), event.getEventType());
        }
    }

    private void insertEvent(SecurityEventDO event) {
        try {
            if (event.getCreateTime() == null) {
                event.setCreateTime(LocalDateTime.now());
            }
            securityEventMapper.insert(event);
        } catch (Exception e) {
            log.error("异步落库安全事件失败: ip={}, type={}", event.getIpaddr(), event.getEventType(), e);
        }
    }

    @PreDestroy
    public void shutdown() {
        eventExecutor.shutdown();
    }

    @Override
    public List<SecurityEventDO> getRecentByPrincipal(String principal, int limit) {
        if (StrUtil.isBlank(principal)) {
            return java.util.Collections.emptyList();
        }
        int safeLimit = Math.max(1, Math.min(limit, 200));
        LambdaQueryWrapper<SecurityEventDO> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(SecurityEventDO::getPrincipal, principal.trim());
        wrapper.orderByDesc(SecurityEventDO::getCreateTime);
        wrapper.last("LIMIT " + safeLimit);
        return securityEventMapper.selectList(wrapper);
    }

    @Override
    public Map<String, Object> getDashboardStats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        LocalDateTime todayStart = LocalDateTime.of(LocalDate.now(), LocalTime.MIN);

        // 单条聚合 SQL 一次性汇总今日各类指标，替代原先 9 次独立 COUNT 查询
        Map<String, Object> counts = securityEventMapper.selectTodayDashboardCounts(todayStart);
        stats.put("todayTotal", longMetric(counts, "todayTotal"));
        stats.put("todayBlocked", longMetric(counts, "todayBlocked"));
        stats.put("todayForbidden", longMetric(counts, "todayForbidden"));
        stats.put("todayWarning", longMetric(counts, "todayWarning"));
        stats.put("todayChallenge", longMetric(counts, "todayChallenge"));
        stats.put("todayUaBlock", longMetric(counts, "todayUaBlock"));
        stats.put("todayReplayBlock", longMetric(counts, "todayReplayBlock"));
        stats.put("todayHoneypot", longMetric(counts, "todayHoneypot"));
        stats.put("todayPermissionDenied", longMetric(counts, "todayPermissionDenied"));
        stats.put("todayRateLimit", longMetric(counts, "todayRateLimit"));
        stats.put("todayPathScan", longMetric(counts, "todayPathScan"));

        // 活跃风险主体：一次读取同时产出封禁数、等级分布和 Top 列表，避免重复扫描 Redis
        List<RiskSubjectVO> subjects;
        try {
            subjects = antiBotRiskService.getActiveRiskList();
        } catch (Exception e) {
            subjects = java.util.Collections.emptyList();
        }
        int activeBlockedCount = 0;
        Map<String, Long> levelDistribution = new LinkedHashMap<>();
        for (RiskSubjectVO vo : subjects) {
            if (Boolean.TRUE.equals(vo.getBlocked())) {
                activeBlockedCount++;
            }
            String levelText = vo.getRiskLevelText() == null ? "未知" : vo.getRiskLevelText();
            levelDistribution.merge(levelText, 1L, Long::sum);
        }
        stats.put("activeBlockedCount", activeBlockedCount);
        stats.put("activeRiskCount", subjects.size());
        stats.put("riskLevelDistribution", levelDistribution);
        stats.put("topRiskSubjects", subjects.stream().limit(5).toList());
        // 下发当前生效的最高档阈值，供前端进度条按真实配置渲染而非硬编码 120
        stats.put("riskBanScore", securityConfigPort != null ? securityConfigPort.getRiskBanScore() : 120);

        return stats;
    }

    /** 兼容 MySQL 不同驱动/大小写别名返回的数字类型（BigDecimal / Long / Integer） */
    private long longMetric(Map<String, Object> row, String key) {
        if (row == null || row.isEmpty()) {
            return 0L;
        }
        Object val = row.get(key);
        if (val == null) {
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(key)) {
                    val = entry.getValue();
                    break;
                }
            }
        }
        if (val instanceof Number number) {
            return number.longValue();
        }
        if (val != null) {
            try {
                return Long.parseLong(val.toString().trim());
            } catch (NumberFormatException ignored) {
                return 0L;
            }
        }
        return 0L;
    }

    @Override
    public void delete(Long id) {
        securityEventMapper.deleteById(id);
    }

    @Override
    public void clear() {
        securityEventMapper.delete(new LambdaQueryWrapper<>());
    }

    @Override
    public int purgeBefore(java.time.LocalDateTime cutoff) {
        return securityEventMapper.deleteOlderThan(cutoff);
    }
}
