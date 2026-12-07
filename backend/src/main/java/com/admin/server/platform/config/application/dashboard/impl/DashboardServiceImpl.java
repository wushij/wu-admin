package com.admin.server.platform.config.application.dashboard.impl;
import lombok.RequiredArgsConstructor;

import cn.hutool.json.JSONUtil;
import com.admin.server.platform.config.infrastructure.persistence.po.DashboardStatsRowDO;
import com.admin.server.platform.config.infrastructure.persistence.po.LoginLogDO;
import com.admin.server.platform.iam.api.DataScopeFacade;
import com.admin.server.platform.iam.api.IdentityFacade;
import com.admin.server.platform.iam.api.IdentityStatsFacade;
import com.admin.server.platform.config.infrastructure.persistence.mapper.DashboardMapper;
import com.admin.server.platform.config.infrastructure.persistence.mapper.LoginLogMapper;
import com.admin.server.platform.config.application.SystemConfigHelper;
import com.admin.server.platform.config.application.SysConfigGroupService;
import com.admin.server.platform.config.application.dashboard.DashboardService;
import com.admin.server.platform.config.application.dashboard.vo.RecentLoginVO;
import com.admin.server.platform.messaging.api.MessagingFacade;
import com.admin.server.platform.support.api.FileFacade;
import com.admin.server.platform.support.api.OnlineUserFacade;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class DashboardServiceImpl implements DashboardService {

    private static final String VISIT_COUNT_KEY = "dashboard:visit:date:";
    /** v4：userCount、userToday、userYesterday 排除未审批通过的用户（只统计 status IN (0, 1)） */
    private static final String STATS_AGGREGATE_CACHE_KEY = "dashboard:stats:aggregate:v4";
    /** 计数类统计缓存时长（分钟级延迟可接受） */
    private static final long STATS_CACHE_MINUTES = 2;

    private final DashboardMapper dashboardMapper;
    private final LoginLogMapper loginLogMapper;
    private final IdentityFacade identityFacade;
    private final DataScopeFacade dataScopeFacade;
    private final IdentityStatsFacade identityStatsFacade;
    private final RedissonClient redissonClient;
    private final OnlineUserFacade onlineUserFacade;
    private final SystemConfigHelper systemConfigHelper;
    private final SysConfigGroupService configGroupService;
    private final MessagingFacade messagingFacade;
    private final FileFacade fileFacade;

    @Override
    public Map<String, Object> getStats(Long loginUserId) {
        if (loginUserId != null) {
            onlineUserFacade.touchLastAccess(loginUserId);
        }

        LocalDateTime todayStart = LocalDate.now().atStartOfDay();
        LocalDateTime yesterdayStart = todayStart.minusDays(1);

        Map<String, Object> stats = new HashMap<>();
        putConfigFields(stats);

        DashboardStatsRowDO row = loadAggregateStatsRow(todayStart, yesterdayStart);
        putAggregateFields(stats, row);
        putScopedUserAndDeptStats(stats, loginUserId, todayStart, yesterdayStart);
        putLoginStatsFresh(stats, todayStart, yesterdayStart);
        putFileCountFresh(stats);
        putJobStatsFresh(stats);
        putApprovalPendingFresh(stats, loginUserId);
        putTicketPendingFresh(stats, loginUserId);

        stats.put("onlineCount", onlineUserFacade.countOnlineUsers());
        stats.put("todayVisits", getDayVisitCount(LocalDate.now()));
        stats.put("yesterdayVisits", getDayVisitCount(LocalDate.now().minusDays(1)));
        stats.put("configGroupCount", configGroupService.listAll().size());
        if (loginUserId != null) {
            stats.put("chatUnreadCount", messagingFacade.unreadCount(loginUserId));
        }

        return stats;
    }

    @Override
    public List<RecentLoginVO> getRecentLogins() {
        List<LoginLogDO> logs = loginLogMapper.selectList(new LambdaQueryWrapper<LoginLogDO>()
                .orderByDesc(LoginLogDO::getLoginTime)
                .last("LIMIT 8"));
        Set<Long> userIds = logs.stream()
                .map(LoginLogDO::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, IdentityFacade.UserInfo> userMap = userIds.isEmpty()
                ? Map.of()
                : identityFacade.getUsers(userIds);
        return logs.stream().map(log -> {
            RecentLoginVO vo = new RecentLoginVO();
            vo.setUserId(log.getUserId());
            vo.setUsername(log.getUsername());
            vo.setIpaddr(log.getIpaddr());
            vo.setLoginLocation(log.getLoginLocation());
            vo.setBrowser(log.getBrowser());
            vo.setOs(log.getOs());
            vo.setStatus(log.getStatus());
            vo.setLoginTime(log.getLoginTime());
            IdentityFacade.UserInfo user = log.getUserId() != null ? userMap.get(log.getUserId()) : null;
            if (user != null) {
                vo.setNickname(user.nickname());
                vo.setAvatar(user.avatar());
            }
            return vo;
        }).collect(Collectors.toList());
    }

    @Override
    public void recordVisit(Long loginUserId) {
        if (loginUserId != null) {
            onlineUserFacade.touchLastAccess(loginUserId);
        }
        String today = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE);
        RBucket<Long> bucket = redissonClient.getBucket(VISIT_COUNT_KEY + today);
        Long count = bucket.get();
        setWithTtl(bucket, (count == null ? 0L : count) + 1, 7, TimeUnit.DAYS);
    }

    private DashboardStatsRowDO loadAggregateStatsRow(LocalDateTime todayStart, LocalDateTime yesterdayStart) {
        String cacheKey = STATS_AGGREGATE_CACHE_KEY + ":" + LocalDate.now();
        RBucket<String> cacheBucket = redissonClient.getBucket(cacheKey);
        String cached = cacheBucket.get();
        if (cached != null) {
            return JSONUtil.toBean(cached, DashboardStatsRowDO.class);
        }
        DashboardStatsRowDO row = dashboardMapper.selectAggregateStats(
                todayStart,
                yesterdayStart,
                LocalDateTime.now());
        setWithTtl(cacheBucket, JSONUtil.toJsonStr(row), STATS_CACHE_MINUTES, TimeUnit.MINUTES);
        return row;
    }

    private void putConfigFields(Map<String, Object> stats) {
        systemConfigHelper.fillDashboardConfigFields(stats);
    }

    private void putAggregateFields(Map<String, Object> stats, DashboardStatsRowDO row) {
        stats.put("userCount", longVal(row.getUserCount()));
        stats.put("roleCount", longVal(row.getRoleCount()));
        stats.put("menuCount", longVal(row.getMenuCount()));
        stats.put("deptCount", longVal(row.getDeptCount()));
        stats.put("postCount", longVal(row.getPostCount()));

        stats.put("userPendingCount", longVal(row.getUserPendingCount()));
        stats.put("userDisabledCount", longVal(row.getUserDisabledCount()));

        stats.put("ticketOpenCount", longVal(row.getTicketOpenCount()));
        stats.put("ticketOverdueCount", longVal(row.getTicketOverdueCount()));
        stats.put("approvalPendingCount", longVal(row.getApprovalPendingCount()));

        stats.put("userTrend", trendPercent(longVal(row.getUserToday()), longVal(row.getUserYesterday())));
        stats.put("roleTrend", trendPercent(longVal(row.getRoleToday()), longVal(row.getRoleYesterday())));
        stats.put("deptTrend", trendPercent(longVal(row.getDeptToday()), longVal(row.getDeptYesterday())));
        stats.put("menuTrend", 0);
    }

    /**
     * 今日登录成功/失败与欢迎区「在线用户」「今日访问」一样实时查询。
     * 聚合缓存 2 分钟，登录后进工作台会看到旧数字。
     */
    private void putLoginStatsFresh(Map<String, Object> stats, LocalDateTime todayStart, LocalDateTime yesterdayStart) {
        stats.put("todayLoginSuccess", loginLogMapper.selectCount(new LambdaQueryWrapper<LoginLogDO>()
                .eq(LoginLogDO::getStatus, 0)
                .ge(LoginLogDO::getLoginTime, todayStart)));
        stats.put("todayLoginFail", loginLogMapper.selectCount(new LambdaQueryWrapper<LoginLogDO>()
                .eq(LoginLogDO::getStatus, 1)
                .ge(LoginLogDO::getLoginTime, todayStart)));
        stats.put("yesterdayLoginSuccess", loginLogMapper.selectCount(new LambdaQueryWrapper<LoginLogDO>()
                .eq(LoginLogDO::getStatus, 0)
                .ge(LoginLogDO::getLoginTime, yesterdayStart)
                .lt(LoginLogDO::getLoginTime, todayStart)));
    }

    /** 文件数量每次实时查询，与文件管理列表口径一致（排除聊天目录、仅未删除） */
    private void putFileCountFresh(Map<String, Object> stats) {
        stats.put("fileCount", fileFacade.countForGroupSidebar(null, null, null));
    }

    /** 定时任务数量每次实时查询，不走聚合缓存 */
    private void putJobStatsFresh(Map<String, Object> stats) {
        long jobTotal = dashboardMapper.countJobTotal();
        long jobRunning = dashboardMapper.countJobRunning();
        stats.put("jobTotalCount", jobTotal);
        stats.put("jobRunningCount", jobRunning);
        stats.put("jobPausedCount", Math.max(0, jobTotal - jobRunning));
    }

    /** 待我审批数量：仅统计指定当前用户为审批人且未处理的单据 */
    private void putApprovalPendingFresh(Map<String, Object> stats, Long loginUserId) {
        long count = loginUserId != null && loginUserId > 0
                ? dashboardMapper.countApprovalPendingByApprover(loginUserId)
                : 0L;
        stats.put("approvalPendingCount", count);
    }

    /** 待我处理工单：指定当前用户为处理人，或全员通知（assignee=0）且状态为待处理 */
    private void putTicketPendingFresh(Map<String, Object> stats, Long loginUserId) {
        if (loginUserId == null || loginUserId <= 0) {
            stats.put("ticketOpenCount", 0L);
            stats.put("ticketOverdueCount", 0L);
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        stats.put("ticketOpenCount", dashboardMapper.countTicketOpenByAssignee(loginUserId));
        stats.put("ticketOverdueCount", dashboardMapper.countTicketOverdueByAssignee(loginUserId, now));
    }

    /**
     * 组织权限隔离：用户总数、待审用户、停用用户、部门总数等指标按当前登录用户的数据权限范围动态计算。
     * 若为超级管理员或拥有全部数据权限，则保持全局聚合大盘统计；
     * 若为普通用户/非全量权限，则严格遵循 DataScope 过滤口径，与用户管理列表保持 100% 一致。
     */
    private void putScopedUserAndDeptStats(Map<String, Object> stats, Long loginUserId,
                                           LocalDateTime todayStart, LocalDateTime yesterdayStart) {
        if (dataScopeFacade.currentScope().all()) {
            return;
        }

        // 1~3. 用户总数、待审、停用、今日/昨日新增（口径与用户管理列表一致）
        IdentityStatsFacade.UserStats userStats =
                identityStatsFacade.currentUserStats(todayStart, yesterdayStart);
        stats.put("userCount", userStats.activeTotal());
        stats.put("userPendingCount", userStats.pending());
        stats.put("userDisabledCount", userStats.disabled());
        stats.put("userTrend", trendPercent(userStats.todayNew(), userStats.yesterdayNew()));

        // 4. 部门总数与趋势
        IdentityStatsFacade.DeptStats deptStats =
                identityStatsFacade.currentDeptStats(todayStart, yesterdayStart);
        stats.put("deptCount", deptStats.total());
        stats.put("deptTrend", trendPercent(deptStats.todayNew(), deptStats.yesterdayNew()));
    }

    private long longVal(Long value) {
        return value != null ? value : 0L;
    }

    private long getDayVisitCount(LocalDate date) {
        RBucket<Long> bucket = redissonClient.getBucket(VISIT_COUNT_KEY + date.format(DateTimeFormatter.ISO_LOCAL_DATE));
        Long count = bucket.get();
        return count != null ? count : 0;
    }

    private int trendPercent(long todayNew, long yesterdayNew) {
        if (yesterdayNew <= 0) {
            return todayNew > 0 ? 100 : 0;
        }
        return (int) Math.round((todayNew - yesterdayNew) * 100.0 / yesterdayNew);
    }

    @SuppressWarnings("deprecation")
    private <V> void setWithTtl(RBucket<V> bucket, V value, long duration, TimeUnit unit) {
        bucket.set(value, duration, unit);
    }
}
