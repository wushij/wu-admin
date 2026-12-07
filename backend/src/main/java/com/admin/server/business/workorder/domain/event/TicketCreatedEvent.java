package com.admin.server.business.workorder.domain.event;

import com.admin.server.shared.domain.event.DomainEvent;

import java.time.LocalDateTime;

/**
 * 工单创建事件。
 */
public record TicketCreatedEvent(Long ticketId,
                                 String ticketNo,
                                 String title,
                                 Long creatorUserId,
                                 Long assigneeUserId,
                                 LocalDateTime occurredAt) implements DomainEvent {
}
