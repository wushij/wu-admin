package com.admin.server.business.workorder.domain.event;

import com.admin.server.shared.domain.event.DomainEvent;

import java.time.LocalDateTime;

/**
 * 审批单决策事件（通过 / 驳回）。
 *
 * @param action {@code APPROVE} 或 {@code REJECT}
 */
public record ApprovalDecidedEvent(Long formId,
                                   String formNo,
                                   String formType,
                                   String action,
                                   Long applicantUserId,
                                   Long operatorUserId,
                                   LocalDateTime occurredAt) implements DomainEvent {
}
