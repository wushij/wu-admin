package com.admin.server.business.workorder.application.port;

import java.util.List;

/**
 * 站内通知端口。
 *
 * <p>由 {@code infrastructure/client/NotificationClient} 实现，过渡期调用旧 {@code NoticeService}。</p>
 */
public interface NotificationPort {

    /**
     * 单条通知。
     */
    record Message(Long userId, String title, String content, String bizType, Long bizId) {
    }

    void send(Message message);

    void sendBatch(List<Message> messages);

    /** 标记某业务单据关联的通知为已读 */
    void markRead(Long userId, String bizType, Long bizId);

    /** 按业务单据清理通知（删除工单时调用） */
    void deleteByBiz(String bizType, Long bizId, boolean physical);
}
