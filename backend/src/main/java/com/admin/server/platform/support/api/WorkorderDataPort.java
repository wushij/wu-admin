package com.admin.server.platform.support.api;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 工单数据契约（导出与清理用，消费方定义、业务方实现）。
 *
 * <p>support 是底座，编译期不认识任何 business 包；运行时由
 * {@code business/workorder/infrastructure/client} 提供实现。</p>
 */
public interface WorkorderDataPort {

    /**
     * 工单导出行。
     */
    record TicketRow(String ticketNo, String title, String status, String priority,
                     String creatorName, String assigneeName,
                     LocalDateTime deadline, LocalDateTime createTime) {
    }

    /**
     * 审批单导出行。
     */
    record ApprovalRow(String formNo, String title, String formType, String status,
                       String applicantName, String approverName,
                       LocalDateTime createTime, LocalDateTime updateTime) {
    }

    List<TicketRow> exportTickets(int pageNo, int pageSize, String title, String status,
                                  String priority, Long assigneeUserId, Long currentUserId);

    List<ApprovalRow> exportApprovals(int pageNo, int pageSize, String title,
                                      String formType, String status, Long currentUserId);

    int purgeExpiredRecycleBin(LocalDateTime cutoff);
}
