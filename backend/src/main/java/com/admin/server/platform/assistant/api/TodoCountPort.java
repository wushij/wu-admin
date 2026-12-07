package com.admin.server.platform.assistant.api;

/**
 * 待办统计契约（消费方定义、业务方实现）。
 *
 * <p>AI 助手是底座能力，编译期不认识 workorder；运行时由
 * {@code business/workorder/infrastructure/client} 提供实现。</p>
 */
public interface TodoCountPort {

    long countAssignedOpenTickets(Long userId);

    long countPendingApproval(Long userId);
}
