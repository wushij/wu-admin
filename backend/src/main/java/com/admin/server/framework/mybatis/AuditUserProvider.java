package com.admin.server.framework.mybatis;

/**
 * 审计用户提供者 SPI。
 *
 * <p>持久化层的审计字段填充（creator/updater）不应静态依赖 Web 会话工具，
 * 否则定时任务、消息消费等无请求上下文的场景会被迫写兼容分支。
 * 由 {@code platform/iam} 提供实现，框架层只依赖接口。</p>
 */
public interface AuditUserProvider {

    /**
     * 当前操作人登录名；无登录上下文时返回空字符串。
     */
    String currentUsername();
}
