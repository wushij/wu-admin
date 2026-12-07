package com.admin.server.platform.messaging.api;

import java.util.List;

/**
 * 站内信契约（供兄弟上下文调用）。
 *
 * <p>业务上下文发通知只依赖本接口，不接触 {@code NoticeDO} 或消息模块的 Mapper。</p>
 */
public interface NotificationFacade {

    /**
     * 单条通知。
     */
    record NotificationMessage(Long userId, String title, String content, String bizType, Long bizId) {
    }

    void send(NotificationMessage message);

    void sendBatch(List<NotificationMessage> messages);

    /** 标记某业务单据关联的通知为已读 */
    void markRead(Long userId, String bizType, Long bizId);

    /** 按业务单据清理通知 */
    void deleteByBiz(String bizType, Long bizId, boolean physical);
}
