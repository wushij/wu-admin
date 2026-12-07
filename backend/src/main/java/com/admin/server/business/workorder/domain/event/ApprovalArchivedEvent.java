package com.admin.server.business.workorder.domain.event;

import com.admin.server.shared.domain.event.DomainEvent;

import java.time.LocalDateTime;

/**
 * 审批单归档事件。
 */
public record ApprovalArchivedEvent(Long formId,
                                    String formNo,
                                    Long operatorUserId,
                                    LocalDateTime occurredAt) implements DomainEvent {
}
