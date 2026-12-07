package com.admin.server.platform.messaging.api;

import com.admin.server.common.core.PageResult;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 消息中心契约（供兄弟上下文读取未读数、公告、短信/邮件日志与执行清理任务）。
 */
public interface MessagingFacade {

    record AnnounceInfo(Long id, String title, String content, Integer noticeType, Integer status,
                        Long createBy, String createName, LocalDateTime createTime) {
    }

    record SmsLogInfo(Long id, String phone, String content, String smsType, String templateId,
                      String provider, Integer status, String resultMsg, String bizId,
                      LocalDateTime sendTime, Long userId, String bizType, String ip,
                      LocalDateTime createTime) {
    }

    record EmailLogInfo(Long id, String email, String subject, String content, String scene,
                        String provider, Integer status, String resultMsg, String ip,
                        LocalDateTime createTime) {
    }

    /** 当前用户未读私聊数 */
    long unreadCount(Long userId);

    int purgeOldMessages(LocalDateTime cutoff);

    int purgeOldGroupMessages(LocalDateTime cutoff);

    int purgeReadNoticesBefore(LocalDateTime cutoff);

    /** 已发布公告，按创建时间倒序 */
    List<AnnounceInfo> getLatestPublishedAnnounces(int limit);

    // ===== 短信 =====

    boolean sendTestSmsCode(String phone, String code, String templateCode);

    SmsLogInfo getLatestSmsLogByPhone(String phone);

    List<SmsLogInfo> listRecentSmsLogs(int limit);

    PageResult<SmsLogInfo> pageSmsLogs(int pageNo, int pageSize, String phone, Integer status);

    void deleteSmsLog(Long id);

    void deleteSmsLogs(Collection<Long> ids);

    void clearSmsLogs();

    // ===== 邮件 =====

    /** 发送测试邮件；返回 null 表示成功，否则返回错误信息 */
    String sendTestEmail(String toEmail);

    List<EmailLogInfo> listRecentEmailLogs(int limit);

    PageResult<EmailLogInfo> pageEmailLogs(int pageNo, int pageSize, String email, Integer status);

    void deleteEmailLog(Long id);

    void deleteEmailLogs(Collection<Long> ids);

    void clearEmailLogs();
}
