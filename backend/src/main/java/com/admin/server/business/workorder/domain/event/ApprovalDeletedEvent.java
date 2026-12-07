package com.admin.server.business.workorder.domain.event;

import com.admin.server.shared.domain.event.DomainEvent;

import java.time.LocalDateTime;

/**
 * 审批单删除事件。
 */
public record ApprovalDeletedEvent(Long formId,
                                   boolean permanent,
                                   Long operatorUserId,
                                   LocalDateTime occurredAt) implements DomainEvent {
}
