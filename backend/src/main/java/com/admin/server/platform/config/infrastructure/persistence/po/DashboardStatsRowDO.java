package com.admin.server.platform.config.infrastructure.persistence.po;

import lombok.Data;

/**
 * 工作台统计聚合查询单行结果数据对象（{@link com.admin.server.platform.config.infrastructure.persistence.mapper.DashboardMapper#selectAggregateStats}）
 */
@Data
public class DashboardStatsRowDO {

    private Long userCount;
    private Long userPendingCount;
    private Long userDisabledCount;
    private Long userToday;
    private Long userYesterday;

    private Long roleCount;
    private Long roleToday;
    private Long roleYesterday;

    private Long menuCount;

    private Long deptCount;
    private Long deptToday;
    private Long deptYesterday;

    private Long postCount;

    private Long todayLoginSuccess;
    private Long todayLoginFail;
    private Long yesterdayLoginSuccess;

    private Long ticketOpenCount;
    private Long ticketOverdueCount;

    private Long approvalPendingCount;

    private Long jobTotalCount;
    private Long jobRunningCount;
}
