package com.admin.server.business.workorder.application.dto;

import java.time.LocalDateTime;

/**
 * 编辑工单的应用层入参。
 *
 * <p>{@code assigneeUserId} 为 {@code null} 表示不修改处理人，与旧接口语义一致。</p>
 */
public record TicketUpdateData(
        Long id,
        String title,
        String description,
        String priority,
        Long assigneeUserId,
        LocalDateTime deadline) {
}
