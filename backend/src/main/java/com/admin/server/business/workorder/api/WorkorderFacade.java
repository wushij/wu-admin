package com.admin.server.business.workorder.api;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 工单与审批契约（供兄弟上下文与平台底座调用）。
 *
 * <p>平台侧（导出、定时清理、AI 工具）只依赖本接口的纯数据 DTO，
 * 不接触 workorder 的 PO、Mapper、聚合根或应用服务。</p>
 */
public interface WorkorderFacade {

    /** 指定处理人的未关闭工单数 */
    long countAssignedOpenTickets(Long userId);

    /** 指定审批人的待审批数量（含注册审核权限的兜底口径） */
    long countPendingApproval(Long userId);

    /** 彻底删除回收站中超过保留期的工单，返回删除条数 */
    int purgeExpiredRecycleBin(LocalDateTime cutoff);

    /** 工单导出数据（分页），权限口径与列表一致 */
    List<TicketExportRow> exportTickets(int pageNo, int pageSize, String title, String status,
                                        String priority, Long assigneeUserId, Long currentUserId);

    /** 审批单导出数据（分页），权限口径与列表一致 */
    List<ApprovalExportRow> exportApprovals(int pageNo, int pageSize, String title,
                                            String formType, String status, Long currentUserId);

    /**
     * 工单导出行。
     */
    record TicketExportRow(String ticketNo, String title, String status, String priority,
                           String creatorName, String assigneeName,
                           LocalDateTime deadline, LocalDateTime createTime) {
    }

    /**
     * 审批单导出行。
     */
    record ApprovalExportRow(String formNo, String title, String formType, String status,
                             String applicantName, String approverName,
                             LocalDateTime createTime, LocalDateTime updateTime) {
    }
}
