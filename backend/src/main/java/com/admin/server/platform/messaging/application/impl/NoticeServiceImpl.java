package com.admin.server.platform.messaging.application.impl;
import lombok.RequiredArgsConstructor;

import com.admin.server.common.exception.BusinessException;
import com.admin.server.platform.messaging.infrastructure.persistence.po.NoticeDO;
import com.admin.server.platform.messaging.infrastructure.persistence.mapper.NoticeMapper;
import com.admin.server.platform.messaging.application.NoticeService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 站内信服务。
 *
 * <p><b>不再反查业务表：</b>原实现通过 {@code @Lazy TicketService/ApprovalFormService}
 * 判断「孤儿通知」并过滤，导致底座反向依赖业务。现在改为：
 * 业务单据删除时通过领域事件主动调用 {@code NotificationFacade#deleteByBiz} 清理，
 * 存量孤儿数据由一次性脚本处理（见文档 6.5 ⑤）。</p>
 */
@Service
@RequiredArgsConstructor
public class NoticeServiceImpl implements NoticeService {

    private final NoticeMapper noticeMapper;

    @Override
    public long unreadCount(Long userId) {
        Long count = noticeMapper.selectCount(new LambdaQueryWrapper<NoticeDO>()
                .eq(NoticeDO::getUserId, userId)
                .eq(NoticeDO::getReadStatus, 0));
        return count == null ? 0L : count;
    }

    @Override
    public List<NoticeDO> myList(Long userId) {
        return noticeMapper.selectList(new LambdaQueryWrapper<NoticeDO>()
                .eq(NoticeDO::getUserId, userId)
                .orderByDesc(NoticeDO::getCreateTime)
                .last("limit 50"));
    }

    @Override
    public void markRead(Long userId, Long noticeId) {
        NoticeDO notice = noticeMapper.selectById(noticeId);
        if (notice == null || !userId.equals(notice.getUserId())) {
            throw new BusinessException(404, "消息不存在");
        }
        notice.setReadStatus(1);
        noticeMapper.updateById(notice);
    }

    @Override
    public void deleteNotice(Long userId, Long noticeId) {
        NoticeDO notice = noticeMapper.selectById(noticeId);
        if (notice == null || !userId.equals(notice.getUserId())) {
            return;
        }
        noticeMapper.deleteById(noticeId);
    }

    @Override
    public void markAllRead(Long userId) {
        noticeMapper.markAllReadByUserId(userId);
    }

    @Override
    public void markReadByBiz(Long userId, String bizType, Long bizId) {
        if (userId == null || userId <= 0 || bizType == null || bizType.isEmpty() || bizId == null || bizId <= 0) {
            return;
        }
        noticeMapper.markReadByBiz(userId, bizType, bizId);
    }

    @Override
    public void sendNotice(NoticeDO notice) {
        if (notice != null) {
            noticeMapper.insert(notice);
        }
    }

    @Override
    public void sendNoticeBatch(List<NoticeDO> notices) {
        if (notices != null && !notices.isEmpty()) {
            noticeMapper.insertBatch(notices);
        }
    }

    @Override
    public void deleteNoticeByBiz(String bizType, Long bizId, boolean physical) {
        if (bizType == null || bizId == null) {
            return;
        }
        if (physical) {
            noticeMapper.deletePhysicalByBiz(bizType, bizId);
        } else {
            noticeMapper.delete(new LambdaQueryWrapper<NoticeDO>()
                    .eq(NoticeDO::getBizType, bizType)
                    .eq(NoticeDO::getBizId, bizId));
        }
    }

    @Override
    public int purgeReadBefore(java.time.LocalDateTime cutoff) {
        return noticeMapper.deleteReadOlderThan(cutoff);
    }
}
