package com.admin.server.platform.messaging.application;
import com.admin.server.platform.messaging.api.MessagingFacade;

import com.admin.server.common.core.PageResult;
import com.admin.server.platform.messaging.application.AnnounceService;
import com.admin.server.platform.messaging.application.ChatService;
import com.admin.server.platform.messaging.application.EmailLogService;
import com.admin.server.platform.messaging.application.NoticeService;
import com.admin.server.platform.messaging.application.SmsLogService;
import com.admin.server.platform.messaging.infrastructure.persistence.po.AnnounceDO;
import com.admin.server.platform.messaging.infrastructure.persistence.po.EmailLogDO;
import com.admin.server.platform.messaging.infrastructure.persistence.po.SmsLogDO;
import com.admin.server.platform.messaging.infrastructure.sms.SmsServiceFactory;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 消息中心契约实现。
 */
@Service
public class MessagingFacadeImpl implements MessagingFacade {

    private final ChatService chatService;
    private final NoticeService noticeService;
    private final AnnounceService announceService;
    private final SmsLogService smsLogService;
    private final EmailLogService emailLogService;
    private final SmsServiceFactory smsServiceFactory;
    private final EmailCodeService emailCodeService;

    public MessagingFacadeImpl(ChatService chatService,
                               NoticeService noticeService,
                               AnnounceService announceService,
                               SmsLogService smsLogService,
                               EmailLogService emailLogService,
                               SmsServiceFactory smsServiceFactory,
                               EmailCodeService emailCodeService) {
        this.chatService = chatService;
        this.noticeService = noticeService;
        this.announceService = announceService;
        this.smsLogService = smsLogService;
        this.emailLogService = emailLogService;
        this.smsServiceFactory = smsServiceFactory;
        this.emailCodeService = emailCodeService;
    }

    @Override
    public long unreadCount(Long userId) {
        return userId == null ? 0L : chatService.unreadCount(userId);
    }

    @Override
    public int purgeOldMessages(LocalDateTime cutoff) {
        return chatService.purgeOldMessages(cutoff);
    }

    @Override
    public int purgeOldGroupMessages(LocalDateTime cutoff) {
        return chatService.purgeOldGroupMessages(cutoff);
    }

    @Override
    public int purgeReadNoticesBefore(LocalDateTime cutoff) {
        return noticeService.purgeReadBefore(cutoff);
    }

    @Override
    public List<AnnounceInfo> getLatestPublishedAnnounces(int limit) {
        return announceService.getLatestPublishedList(limit).stream().map(this::toAnnounceInfo).toList();
    }

    @Override
    public boolean sendTestSmsCode(String phone, String code, String templateCode) {
        return smsServiceFactory.sendCode(phone, code, templateCode);
    }

    @Override
    public SmsLogInfo getLatestSmsLogByPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        SmsLogDO latest = smsLogService.getOne(new LambdaQueryWrapper<SmsLogDO>()
                .eq(SmsLogDO::getPhone, phone)
                .orderByDesc(SmsLogDO::getCreateTime)
                .last("LIMIT 1"));
        return latest == null ? null : toSmsLogInfo(latest);
    }

    @Override
    public List<SmsLogInfo> listRecentSmsLogs(int limit) {
        int size = limit <= 0 ? 5 : Math.min(limit, 50);
        return smsLogService.list(new LambdaQueryWrapper<SmsLogDO>()
                        .orderByDesc(SmsLogDO::getCreateTime)
                        .last("LIMIT " + size))
                .stream().map(this::toSmsLogInfo).toList();
    }

    @Override
    public PageResult<SmsLogInfo> pageSmsLogs(int pageNo, int pageSize, String phone, Integer status) {
        LambdaQueryWrapper<SmsLogDO> wrapper = new LambdaQueryWrapper<>();
        if (phone != null && !phone.isBlank()) {
            wrapper.like(SmsLogDO::getPhone, phone.trim());
        }
        if (status != null) {
            wrapper.eq(SmsLogDO::getStatus, status);
        }
        wrapper.orderByDesc(SmsLogDO::getCreateTime);
        Page<SmsLogDO> page = smsLogService.page(new Page<>(pageNo, pageSize), wrapper);
        return PageResult.of(page.getRecords().stream().map(this::toSmsLogInfo).toList(), page.getTotal());
    }

    @Override
    public void deleteSmsLog(Long id) {
        smsLogService.removeById(id);
    }

    @Override
    public void deleteSmsLogs(Collection<Long> ids) {
        if (ids != null && !ids.isEmpty()) {
            smsLogService.removeByIds(ids);
        }
    }

    @Override
    public void clearSmsLogs() {
        smsLogService.remove(new LambdaQueryWrapper<>());
    }

    @Override
    public String sendTestEmail(String toEmail) {
        return emailCodeService.sendTestEmail(toEmail);
    }

    @Override
    public List<EmailLogInfo> listRecentEmailLogs(int limit) {
        int size = limit <= 0 ? 5 : Math.min(limit, 50);
        return emailLogService.list(new LambdaQueryWrapper<EmailLogDO>()
                        .orderByDesc(EmailLogDO::getCreateTime)
                        .last("LIMIT " + size))
                .stream().map(this::toEmailLogInfo).toList();
    }

    @Override
    public PageResult<EmailLogInfo> pageEmailLogs(int pageNo, int pageSize, String email, Integer status) {
        LambdaQueryWrapper<EmailLogDO> wrapper = new LambdaQueryWrapper<>();
        if (email != null && !email.isBlank()) {
            wrapper.like(EmailLogDO::getEmail, email.trim());
        }
        if (status != null) {
            wrapper.eq(EmailLogDO::getStatus, status);
        }
        wrapper.orderByDesc(EmailLogDO::getCreateTime);
        Page<EmailLogDO> page = emailLogService.page(new Page<>(pageNo, pageSize), wrapper);
        return PageResult.of(page.getRecords().stream().map(this::toEmailLogInfo).toList(), page.getTotal());
    }

    @Override
    public void deleteEmailLog(Long id) {
        emailLogService.removeById(id);
    }

    @Override
    public void deleteEmailLogs(Collection<Long> ids) {
        if (ids != null && !ids.isEmpty()) {
            emailLogService.removeByIds(ids);
        }
    }

    @Override
    public void clearEmailLogs() {
        emailLogService.remove(new LambdaQueryWrapper<>());
    }

    private AnnounceInfo toAnnounceInfo(AnnounceDO announce) {
        return new AnnounceInfo(
                announce.getId(),
                announce.getTitle(),
                announce.getContent(),
                announce.getNoticeType(),
                announce.getStatus(),
                announce.getCreateBy(),
                announce.getCreateName(),
                announce.getCreateTime());
    }

    private SmsLogInfo toSmsLogInfo(SmsLogDO log) {
        return new SmsLogInfo(
                log.getId(),
                log.getPhone(),
                log.getContent(),
                log.getSmsType(),
                log.getTemplateId(),
                log.getProvider(),
                log.getStatus(),
                log.getResultMsg(),
                log.getBizId(),
                log.getSendTime(),
                log.getUserId(),
                log.getBizType(),
                log.getIp(),
                log.getCreateTime());
    }

    private EmailLogInfo toEmailLogInfo(EmailLogDO log) {
        return new EmailLogInfo(
                log.getId(),
                log.getEmail(),
                log.getSubject(),
                log.getContent(),
                log.getScene(),
                log.getProvider(),
                log.getStatus(),
                log.getResultMsg(),
                log.getIp(),
                log.getCreateTime());
    }
}
