package com.admin.server.business.workorder.domain.event;

import com.admin.server.shared.domain.event.DomainEvent;

import java.time.LocalDateTime;

/**
 * 工单处理人变更事件。
 */
public record TicketAssigneeChangedEvent(Long ticketId,
                                         String ticketNo,
                                         String title,
                                         Long oldAssigneeUserId,
                                         Long newAssigneeUserId,
                                         Long operatorUserId,
                                         LocalDateTime occurredAt) implements DomainEvent {
}
