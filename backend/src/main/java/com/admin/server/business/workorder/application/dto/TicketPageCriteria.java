package com.admin.server.business.workorder.application.dto;

import java.time.LocalDateTime;

/**
 * 工单分页查询条件（应用层内部传输对象）。
 */
public record TicketPageCriteria(
        int pageNo,
        int pageSize,
        String title,
        String status,
        String priority,
        Long assigneeUserId,
        boolean recycleBin,
        LocalDateTime createTimeFrom,
        LocalDateTime createTimeTo) {
}
