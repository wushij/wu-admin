package com.admin.server.business.workorder.application.dto;

import java.time.LocalDateTime;

/**
 * 创建工单的应用层入参。
 */
public record TicketCreateData(
        String title,
        String description,
        String priority,
        Long assigneeUserId,
        LocalDateTime deadline) {
}
