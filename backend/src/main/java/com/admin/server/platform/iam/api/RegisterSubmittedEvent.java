package com.admin.server.platform.iam.api;

import com.admin.server.shared.domain.event.DomainEvent;

import java.time.LocalDateTime;

/**
 * 用户注册提交事件。
 *
 * <p>注册生命周期的语义所有方是 {@code iam}，因此事件定义在 {@code iam/api}：
 * iam 发布，需要注册审核能力的下游模块（如 {@code workorder}）依赖本契约监听。
 * 依赖方向始终是 {@code business → platform/*.api}，iam 不反向认识任何业务模块。</p>
 *
 * <p>禁止把本事件放入 {@code shared}：共享内核只承载通用抽象，放入具体业务事件
 * 会让互不相关的上下文被迫共享业务语义，并掩盖真实依赖方向。</p>
 */
public record RegisterSubmittedEvent(Long userId,
                                     String username,
                                     String nickname,
                                     String mobile,
                                     LocalDateTime occurredAt) implements DomainEvent {
}
