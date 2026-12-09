package com.admin.server.platform.security.infrastructure.persistence.mapper;

import com.admin.server.platform.security.infrastructure.persistence.po.SecurityEventDO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 安全审计与反爬拦截事件 Mapper
 */
@Mapper
public interface SecurityEventMapper extends BaseMapper<SecurityEventDO> {

    /**
     * 单条 SQL 条件聚合统计今日各类安全事件数量，替代原先 9 次独立 COUNT 查询。
     */
    @Select("""
            SELECT
                COALESCE(SUM(CASE WHEN event_type NOT IN ('MANUAL_BLOCK', 'MANUAL_UNBLOCK') THEN 1 ELSE 0 END), 0) AS todayTotal,
                COALESCE(SUM(CASE WHEN action = 'BLOCKED' THEN 1 ELSE 0 END), 0) AS todayBlocked,
                COALESCE(SUM(CASE WHEN action = 'FORBIDDEN' AND event_type <> 'MANUAL_BLOCK' THEN 1 ELSE 0 END), 0) AS todayForbidden,
                COALESCE(SUM(CASE WHEN action = 'WARNING' THEN 1 ELSE 0 END), 0) AS todayWarning,
                COALESCE(SUM(CASE WHEN action = 'CHALLENGE' THEN 1 ELSE 0 END), 0) AS todayChallenge,
                COALESCE(SUM(CASE WHEN event_type = 'UA_BLOCK' THEN 1 ELSE 0 END), 0) AS todayUaBlock,
                COALESCE(SUM(CASE WHEN event_type = 'ANTI_REPLAY' THEN 1 ELSE 0 END), 0) AS todayReplayBlock,
                COALESCE(SUM(CASE WHEN event_type = 'HONEYPOT' THEN 1 ELSE 0 END), 0) AS todayHoneypot,
                COALESCE(SUM(CASE WHEN event_type = 'PERMISSION_DENIED' THEN 1 ELSE 0 END), 0) AS todayPermissionDenied,
                COALESCE(SUM(CASE WHEN event_type = 'RATE_LIMIT' THEN 1 ELSE 0 END), 0) AS todayRateLimit,
                COALESCE(SUM(CASE WHEN event_type = 'PATH_SCAN' THEN 1 ELSE 0 END), 0) AS todayPathScan
            FROM sys_security_event
            WHERE create_time >= #{todayStart}
            """)
    Map<String, Object> selectTodayDashboardCounts(@Param("todayStart") LocalDateTime todayStart);

    /**
     * 物理清理过期的安全事件，避免审计表无限增长。
     */
    @Delete("DELETE FROM sys_security_event WHERE create_time < #{cutoff}")
    int deleteOlderThan(@Param("cutoff") LocalDateTime cutoff);
}
