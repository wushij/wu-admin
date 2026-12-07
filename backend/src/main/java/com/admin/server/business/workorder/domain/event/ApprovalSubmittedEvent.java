package com.admin.server.business.workorder.domain.event;

import com.admin.server.shared.domain.event.DomainEvent;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 审批单提交事件。
 *
 * @param notifyUserIds 需要收到「待处理」通知的用户（普通单为审批人，注册单为全部审核人）
 */
public record ApprovalSubmittedEvent(Long formId,
                                     String formNo,
                                     String formType,
                                     Long applicantUserId,
                                     Long approverUserId,
                                     List<Long> notifyUserIds,
                                     LocalDateTime occurredAt) implements DomainEvent {
}
