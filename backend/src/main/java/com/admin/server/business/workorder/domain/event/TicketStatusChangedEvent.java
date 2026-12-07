package com.admin.server.business.workorder.domain.event;

import com.admin.server.shared.domain.event.DomainEvent;

import java.time.LocalDateTime;

/**
 * 工单状态变更事件。
 */
public record TicketStatusChangedEvent(Long ticketId,
                                       String fromStatus,
                                       String toStatus,
                                       Long operatorUserId,
                                       LocalDateTime occurredAt) implements DomainEvent {
}
