package com.admin.server.business.workorder.domain.event;

import com.admin.server.shared.domain.event.DomainEvent;

import java.time.LocalDateTime;

/**
 * 工单删除事件。
 *
 * @param permanent {@code true} 表示彻底删除，{@code false} 表示进入回收站
 */
public record TicketDeletedEvent(Long ticketId,
                                 boolean permanent,
                                 Long operatorUserId,
                                 LocalDateTime occurredAt) implements DomainEvent {
}
