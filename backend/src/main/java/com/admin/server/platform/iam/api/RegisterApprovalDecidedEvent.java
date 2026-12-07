package com.admin.server.platform.iam.api;

import com.admin.server.shared.domain.event.DomainEvent;

import java.time.LocalDateTime;

/**
 * 注册审核决策事件。
 *
 * <p>语义归属是 {@code iam} 的注册生命周期：用户能否激活由身份上下文决定，
 * 审批执行方（{@code workorder}）在注册审批单决策后发布本事件，iam 监听并
 * 激活或清理用户。事件放在 iam 的 {@code api} 包，使依赖方向保持
 * {@code workorder → platform/iam/api}，避免底座反向依赖业务。</p>
 */
public record RegisterApprovalDecidedEvent(Long userId,
                                           boolean approved,
                                           Long formId,
                                           LocalDateTime occurredAt) implements DomainEvent {
}
