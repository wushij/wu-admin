package com.admin.server.business.workorder.infrastructure.client;

import com.admin.server.business.workorder.application.port.NotificationPort;
import com.admin.server.platform.messaging.api.NotificationFacade;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 站内通知端口实现（防腐层）。
 *
 * <p>只依赖 {@code platform/messaging/api/NotificationFacade}，不再接触
 * {@code NoticeDO} 或消息模块的持久化对象。</p>
 */
@Component
public class NotificationClient implements NotificationPort {

    private final NotificationFacade notificationFacade;

    public NotificationClient(NotificationFacade notificationFacade) {
        this.notificationFacade = notificationFacade;
    }

    @Override
    public void send(Message message) {
        if (message == null) {
            return;
        }
        notificationFacade.send(new NotificationFacade.NotificationMessage(
                message.userId(), message.title(), message.content(),
                message.bizType(), message.bizId()));
    }

    @Override
    public void sendBatch(List<Message> messages) {
        if (messages == null || messages.isEmpty()) {
            return;
        }
        List<NotificationFacade.NotificationMessage> batch = messages.stream()
                .filter(m -> m != null)
                .map(m -> new NotificationFacade.NotificationMessage(
                        m.userId(), m.title(), m.content(), m.bizType(), m.bizId()))
                .toList();
        notificationFacade.sendBatch(batch);
    }

    @Override
    public void markRead(Long userId, String bizType, Long bizId) {
        notificationFacade.markRead(userId, bizType, bizId);
    }

    @Override
    public void deleteByBiz(String bizType, Long bizId, boolean physical) {
        notificationFacade.deleteByBiz(bizType, bizId, physical);
    }
}
