package com.admin.server.platform.messaging.application.impl;

import com.admin.server.platform.messaging.api.NotificationFacade;
import com.admin.server.platform.messaging.application.NoticeService;
import com.admin.server.platform.messaging.infrastructure.persistence.po.NoticeDO;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 站内信契约实现：把纯数据契约转成 {@link NoticeDO} 后委托站内信服务。
 */
@Service
public class NotificationFacadeImpl implements NotificationFacade {

    private final NoticeService noticeService;

    public NotificationFacadeImpl(NoticeService noticeService) {
        this.noticeService = noticeService;
    }

    @Override
    public void send(NotificationMessage message) {
        if (message == null || message.userId() == null || message.userId() <= 0) {
            return;
        }
        noticeService.sendNotice(toNotice(message));
    }

    @Override
    public void sendBatch(List<NotificationMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return;
        }
        List<NoticeDO> notices = messages.stream()
                .filter(m -> m != null && m.userId() != null && m.userId() > 0)
                .map(this::toNotice)
                .toList();
        if (!notices.isEmpty()) {
            noticeService.sendNoticeBatch(notices);
        }
    }

    @Override
    public void markRead(Long userId, String bizType, Long bizId) {
        noticeService.markReadByBiz(userId, bizType, bizId);
    }

    @Override
    public void deleteByBiz(String bizType, Long bizId, boolean physical) {
        noticeService.deleteNoticeByBiz(bizType, bizId, physical);
    }

    private NoticeDO toNotice(NotificationMessage message) {
        NoticeDO notice = new NoticeDO();
        notice.setUserId(message.userId());
        notice.setTitle(message.title());
        notice.setContent(message.content());
        notice.setBizType(message.bizType());
        notice.setBizId(message.bizId());
        notice.setReadStatus(0);
        return notice;
    }
}
