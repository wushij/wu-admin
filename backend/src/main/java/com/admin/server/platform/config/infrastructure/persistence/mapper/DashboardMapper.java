package com.admin.server.platform.config.infrastructure.persistence.mapper;

import com.admin.server.platform.config.infrastructure.persistence.po.DashboardStatsRowDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

@Mapper
public interface DashboardMapper {

    /**
     * 单次查询聚合工作台计数类指标（替代多次 {@code selectCount} 往返）
     */
    @Select({
            "SELECT",
            "  (SELECT COUNT(*) FROM sys_user WHERE deleted = 0 AND status IN (0, 1)) AS user_count,",
            "  (SELECT COUNT(*) FROM sys_user WHERE deleted = 0 AND status = 2) AS user_pending_count,",
            "  (SELECT COUNT(*) FROM sys_user WHERE deleted = 0 AND status = 0) AS user_disabled_count,",
            "  (SELECT COUNT(*) FROM sys_user WHERE deleted = 0 AND status IN (0, 1) AND create_time >= #{todayStart}) AS user_today,",
            "  (SELECT COUNT(*) FROM sys_user WHERE deleted = 0 AND status IN (0, 1) AND create_time >= #{yesterdayStart} AND create_time < #{todayStart}) AS user_yesterday,",
            "  (SELECT COUNT(*) FROM sys_role WHERE deleted = 0) AS role_count,",
            "  (SELECT COUNT(*) FROM sys_role WHERE deleted = 0 AND create_time >= #{todayStart}) AS role_today,",
            "  (SELECT COUNT(*) FROM sys_role WHERE deleted = 0 AND create_time >= #{yesterdayStart} AND create_time < #{todayStart}) AS role_yesterday,",
            "  (SELECT COUNT(*) FROM sys_menu WHERE deleted = 0) AS menu_count,",
            "  (SELECT COUNT(*) FROM sys_dept WHERE deleted = 0) AS dept_count,",
            "  (SELECT COUNT(*) FROM sys_dept WHERE deleted = 0 AND create_time >= #{todayStart}) AS dept_today,",
            "  (SELECT COUNT(*) FROM sys_dept WHERE deleted = 0 AND create_time >= #{yesterdayStart} AND create_time < #{todayStart}) AS dept_yesterday,",
            "  (SELECT COUNT(*) FROM sys_post WHERE deleted = 0) AS post_count,",
            "  (SELECT COUNT(*) FROM sys_login_log WHERE status = 0 AND login_time >= #{todayStart}) AS today_login_success,",
            "  (SELECT COUNT(*) FROM sys_login_log WHERE status = 1 AND login_time >= #{todayStart}) AS today_login_fail,",
            "  (SELECT COUNT(*) FROM sys_login_log WHERE status = 0 AND login_time >= #{yesterdayStart} AND login_time < #{todayStart}) AS yesterday_login_success,",
            "  (SELECT COUNT(*) FROM sys_ticket WHERE deleted = 0 AND status = 'OPEN') AS ticket_open_count,",
            "  (SELECT COUNT(*) FROM sys_ticket WHERE deleted = 0 AND status IN ('OPEN','IN_PROGRESS') AND deadline IS NOT NULL AND deadline < #{now}) AS ticket_overdue_count,",
            "  (SELECT COUNT(*) FROM sys_approval_form WHERE deleted = 0 AND status = 'SUBMITTED') AS approval_pending_count,",
            "  (SELECT COUNT(*) FROM sys_job WHERE deleted = 0) AS job_total_count,",
            "  (SELECT COUNT(*) FROM sys_job WHERE deleted = 0 AND status = 1) AS job_running_count"
    })
    DashboardStatsRowDO selectAggregateStats(@Param("todayStart") LocalDateTime todayStart,
                                             @Param("yesterdayStart") LocalDateTime yesterdayStart,
                                             @Param("now") LocalDateTime now);

    @Select("SELECT COUNT(*) FROM sys_job WHERE deleted = 0")
    long countJobTotal();

    @Select("SELECT COUNT(*) FROM sys_job WHERE deleted = 0 AND status = 1")
    long countJobRunning();

    @Select("SELECT COUNT(*) FROM sys_approval_form WHERE deleted = 0 AND status = 'SUBMITTED' AND approver_user_id = #{approverUserId}")
    long countApprovalPendingByApprover(@Param("approverUserId") Long approverUserId);

    @Select("SELECT COUNT(*) FROM sys_ticket WHERE deleted = 0 AND status = 'OPEN' AND (assignee_user_id = #{assigneeUserId} OR assignee_user_id = 0)")
    long countTicketOpenByAssignee(@Param("assigneeUserId") Long assigneeUserId);

    @Select("SELECT COUNT(*) FROM sys_ticket WHERE deleted = 0 AND status IN ('OPEN','IN_PROGRESS') AND deadline IS NOT NULL AND deadline < #{now} AND (assignee_user_id = #{assigneeUserId} OR assignee_user_id = 0)")
    long countTicketOverdueByAssignee(@Param("assigneeUserId") Long assigneeUserId, @Param("now") LocalDateTime now);
}
