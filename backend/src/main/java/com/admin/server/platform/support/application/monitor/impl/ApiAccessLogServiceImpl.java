package com.admin.server.platform.support.application.monitor.impl;
import lombok.RequiredArgsConstructor;

import com.admin.server.common.core.PageResult;
import com.admin.server.platform.support.interfaces.vo.ApiAccessUserRankVO;
import com.admin.server.platform.support.infrastructure.persistence.po.ApiAccessDailyStatDO;
import com.admin.server.platform.support.infrastructure.persistence.po.ApiAccessLogDO;
import com.admin.server.platform.support.infrastructure.persistence.po.ApiAccessMethodStatDO;
import com.admin.server.platform.support.infrastructure.persistence.po.ApiAccessSummaryDO;
import com.admin.server.platform.support.infrastructure.persistence.po.ApiAccessUserStatDO;
import com.admin.server.platform.iam.api.IdentityFacade;
import com.admin.server.platform.support.infrastructure.persistence.mapper.ApiAccessLogMapper;
import com.admin.server.platform.support.application.monitor.ApiAccessLogService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RDeque;
import org.redisson.api.RedissonClient;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import jakarta.annotation.Resource;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ApiAccessLogServiceImpl extends ServiceImpl<ApiAccessLogMapper, ApiAccessLogDO>
        implements ApiAccessLogService {

    private static final String REDIS_QUEUE_KEY = "api:access:log:queue";
    private static final int BATCH_SIZE = 1000;

    private final RedissonClient redissonClient;
    private final ObjectMapper objectMapper;
    private final IdentityFacade identityFacade;
    /** 定时线程没有外层事务，批量落库必须显式开启事务，否则 MyBatis-Plus 每次都会告警 Transaction not enabled */
    private final TransactionTemplate transactionTemplate;

    private RDeque<String> queue() {
        return redissonClient.getDeque(REDIS_QUEUE_KEY);
    }

    @Override
    @Async
    public void pushToRedis(ApiAccessLogDO accessLog) {
        try {
            String json = objectMapper.writeValueAsString(accessLog);
            queue().addFirst(json);
        } catch (Exception e) {
            log.error("API 访问日志写入 Redis 失败", e);
        }
    }

    @Override
    public void flushFromRedisToDb() {
        try {
            List<ApiAccessLogDO> batch = new ArrayList<>();
            RDeque<String> deque = queue();
            for (int i = 0; i < BATCH_SIZE; i++) {
                String json = deque.pollLast();
                if (json == null) {
                    break;
                }
                try {
                    batch.add(objectMapper.readValue(json, ApiAccessLogDO.class));
                } catch (Exception e) {
                    log.warn("解析 API 日志 JSON 失败: {}", json, e);
                }
            }
            if (!batch.isEmpty()) {
                // 在事务内批量写入：既能让 MyBatis-Plus 走真正的批处理，也能在失败时整体回滚
                transactionTemplate.executeWithoutResult(status -> saveBatch(batch));
                log.debug("API 访问日志批量落库: {} 条", batch.size());
            }
        } catch (Exception e) {
            log.error("API 访问日志批量落库失败", e);
        }
    }

    @Override
    public PageResult<ApiAccessLogDO> page(Integer pageNo, Integer pageSize, Long userId, String apiPath, String method,
                                           Integer success, LocalDateTime startTime, LocalDateTime endTime) {
        Page<ApiAccessLogDO> pageParam = new Page<>(pageNo, pageSize);
        LambdaQueryWrapper<ApiAccessLogDO> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(userId != null, ApiAccessLogDO::getUserId, userId)
                .like(StringUtils.hasText(apiPath), ApiAccessLogDO::getApiPath, apiPath)
                .eq(StringUtils.hasText(method), ApiAccessLogDO::getMethod, method)
                .eq(success != null, ApiAccessLogDO::getSuccess, success)
                .ge(startTime != null, ApiAccessLogDO::getStartTime, startTime)
                .le(endTime != null, ApiAccessLogDO::getEndTime, endTime)
                .orderByDesc(ApiAccessLogDO::getStartTime);
        Page<ApiAccessLogDO> result = super.page(pageParam, wrapper);
        fillUsername(result.getRecords());
        return PageResult.of(result.getRecords(), result.getTotal());
    }

    private void fillUsername(List<ApiAccessLogDO> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        Set<Long> userIds = records.stream()
                .map(ApiAccessLogDO::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, IdentityFacade.UserInfo> userMap = new HashMap<>();
        if (!userIds.isEmpty()) {
            userMap.putAll(identityFacade.getUsers(userIds));
        }
        for (ApiAccessLogDO log : records) {
            if (log.getUserId() == null) {
                log.setUsername("-");
                continue;
            }
            IdentityFacade.UserInfo user = userMap.get(log.getUserId());
            if (user == null) {
                log.setUsername("用户" + log.getUserId());
                continue;
            }
            log.setUsername(user.username());
        }
    }

    @Override
    public Map<String, Object> getStatistics(LocalDate startDate, LocalDate endDate) {
        LocalDateTime start = startDate.atStartOfDay();
        LocalDateTime end = endDate.plusDays(1).atStartOfDay();

        ApiAccessSummaryDO summary = baseMapper.selectSummary(start, end);
        long total = summary != null && summary.getTotalCount() != null ? summary.getTotalCount() : 0L;
        long successCount = summary != null && summary.getSuccessCount() != null ? summary.getSuccessCount() : 0L;
        long failCount = total - successCount;

        Map<String, Map<String, Long>> dailyStats = new LinkedHashMap<>();
        for (LocalDate day = startDate; !day.isAfter(endDate); day = day.plusDays(1)) {
            Map<String, Long> empty = new HashMap<>();
            empty.put("total", 0L);
            empty.put("success", 0L);
            empty.put("fail", 0L);
            dailyStats.put(day.toString(), empty);
        }
        for (ApiAccessDailyStatDO row : baseMapper.selectDailyStats(start, end)) {
            if (row.getStatDate() == null) {
                continue;
            }
            Map<String, Long> dayMap = dailyStats.get(row.getStatDate());
            if (dayMap == null) {
                continue;
            }
            long dayTotal = row.getTotal() != null ? row.getTotal() : 0L;
            long daySuccess = row.getSuccessCount() != null ? row.getSuccessCount() : 0L;
            dayMap.put("total", dayTotal);
            dayMap.put("success", daySuccess);
            dayMap.put("fail", dayTotal - daySuccess);
        }

        List<Map<String, Object>> topPaths = baseMapper.selectTopPaths(start, end, 10).stream()
                .map(row -> {
                    Map<String, Object> m = new HashMap<>();
                    m.put("apiPath", row.getApiPath());
                    m.put("count", row.getCount() != null ? row.getCount() : 0L);
                    return m;
                })
                .collect(Collectors.toList());

        Map<String, Long> methodCount = new HashMap<>();
        for (ApiAccessMethodStatDO row : baseMapper.selectMethodCounts(start, end)) {
            methodCount.put(row.getMethod(), row.getCount() != null ? row.getCount() : 0L);
        }

        Map<Long, Long> userCount = new HashMap<>();
        for (ApiAccessUserStatDO row : baseMapper.selectTopUsers(start, end, 10)) {
            if (row.getUserId() != null) {
                userCount.put(row.getUserId(), row.getCount() != null ? row.getCount() : 0L);
            }
        }
        List<ApiAccessUserRankVO> topUsers = buildTopUsers(userCount, 10);

        Map<String, Object> result = new HashMap<>();
        result.put("totalCount", total);
        result.put("successCount", successCount);
        result.put("failCount", failCount);
        result.put("dailyStats", dailyStats);
        result.put("topPaths", topPaths);
        result.put("methodCount", methodCount);
        result.put("topUsers", topUsers);
        return result;
    }

    private List<ApiAccessUserRankVO> buildTopUsers(Map<Long, Long> userCount, int limit) {
        if (userCount.isEmpty()) {
            return Collections.emptyList();
        }
        List<Map.Entry<Long, Long>> sorted = userCount.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue(), a.getValue()))
                .limit(limit)
                .collect(Collectors.toList());

        Set<Long> userIds = sorted.stream().map(Map.Entry::getKey).collect(Collectors.toSet());
        Map<Long, IdentityFacade.UserInfo> userMap = userIds.isEmpty()
                ? Map.of() : identityFacade.getUsers(userIds);

        List<ApiAccessUserRankVO> result = new ArrayList<>();
        for (Map.Entry<Long, Long> entry : sorted) {
            ApiAccessUserRankVO vo = new ApiAccessUserRankVO();
            vo.setUserId(entry.getKey());
            vo.setCount(entry.getValue());
            IdentityFacade.UserInfo user = userMap.get(entry.getKey());
            if (user != null) {
                vo.setUsername(user.username());
                vo.setNickname(user.nickname());
            } else {
                vo.setUsername("用户" + entry.getKey());
                vo.setNickname("");
            }
            result.add(vo);
        }
        return result;
    }

    @Override
    public int purgeBefore(java.time.LocalDateTime cutoff) {
        return baseMapper.delete(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ApiAccessLogDO>()
                .lt(ApiAccessLogDO::getStartTime, cutoff));
    }
}
