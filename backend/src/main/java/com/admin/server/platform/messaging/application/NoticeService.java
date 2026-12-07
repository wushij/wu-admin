package com.admin.server.platform.messaging.application;

import com.admin.server.platform.messaging.infrastructure.persistence.po.NoticeDO;

import java.util.List;

public interface NoticeService {

    long unreadCount(Long userId);

    List<NoticeDO> myList(Long userId);

    void markRead(Long userId, Long noticeId);

    void deleteNotice(Long userId, Long noticeId);

    void markAllRead(Long userId);

    /** 将当前用户关联某业务的未读站内信标为已读 */
    void markReadByBiz(Long userId, String bizType, Long bizId);

    /** 发送单条站内通知 */
    void sendNotice(NoticeDO notice);

    /** 批量发送站内通知 */
    void sendNoticeBatch(List<NoticeDO> notices);

    /** 按关联业务删除通知（支持逻辑/物理删除） */
    void deleteNoticeByBiz(String bizType, Long bizId, boolean physical);

    /** 清理早于指定时间的已读通知，返回删除条数 */
    int purgeReadBefore(java.time.LocalDateTime cutoff);
}
