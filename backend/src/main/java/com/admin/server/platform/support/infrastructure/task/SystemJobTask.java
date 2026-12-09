package com.admin.server.platform.support.infrastructure.task;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.quartz.annotation.AllowedJobTarget;
import com.admin.server.platform.support.api.WorkorderDataPort;
import com.admin.server.platform.support.application.file.SysFileService;
import com.admin.server.platform.support.application.job.SysJobLogService;
import com.admin.server.platform.messaging.api.MessagingFacade;
import com.admin.server.platform.iam.api.OrgQueryFacade;
import com.admin.server.platform.config.api.SysConfigCacheFacade;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 系统定时任务编排。
 *
 * <p><b>Bean 名必须保持 {@code systemJobTask}</b>：{@code sys_job.invoke_target} 里存的是
 * 这个名称，改名会让 5 个定时任务全部失效。</p>
 *
 * <p><b>只做编排</b>：各清理逻辑由数据所属模块的 Service 提供，任务不再跨包注入 Mapper。</p>
 */
@Slf4j
@AllowedJobTarget
@Component("systemJobTask")
@RequiredArgsConstructor
public class SystemJobTask {

    @Value("${app.job.log-retention-days:30}")
    private int jobLogRetentionDays;

    @Value("${app.job.notice-read-retention-days:90}")
    private int noticeReadRetentionDays;

    @Value("${app.job.ticket-recycle-retention-days:30}")
    private int ticketRecycleRetentionDays;

    @Value("${app.job.chat-message-retention-days:180}")
    private int chatMessageRetentionDays;

    @Value("${app.job.group-chat-message-retention-days:180}")
    private int groupChatMessageRetentionDays;

    private final LogRetentionTask logRetentionTask;
    private final LogAnchorTask logAnchorTask;
    private final OrgQueryFacade orgQueryFacade;
    private final SysConfigCacheFacade sysConfigCacheFacade;
    private final SysJobLogService jobLogService;
    private final WorkorderDataPort workorderDataPort;
    private final SysFileService fileService;
    private final MessagingFacade messagingFacade;

    /** 清理过期操作/登录/API 访问日志（保留天数见 application.yml） */
    @AllowedJobTarget
    public void purgeExpiredLogs() {
        log.info("开始执行过期日志归档清理...");
        logRetentionTask.purgeExpiredLogs();
    }

    /** 为新增操作日志封存 SM2 链锚（抗抵赖） */
    @AllowedJobTarget
    public void sealOperLogAnchors() {
        logAnchorTask.seal();
    }

    /** 巡检全部操作日志链锚：验签 + 区间哈希链校验 */
    @AllowedJobTarget
    public void verifyOperLogAnchors() {
        logAnchorTask.verifyAll();
    }

    /** 清理超过保留期的私聊消息 */
    @AllowedJobTarget
    public void purgeOldChatMessages() {
        if (chatMessageRetentionDays <= 0) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(chatMessageRetentionDays);
        int removed = messagingFacade.purgeOldMessages(cutoff);
        if (removed > 0) {
            log.info("私聊消息清理：删除 {} 条（早于 {}）", removed, cutoff);
        }
    }

    /** 清理超过保留期的群聊消息 */
    @AllowedJobTarget
    public void purgeOldGroupChatMessages() {
        if (groupChatMessageRetentionDays <= 0) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(groupChatMessageRetentionDays);
        int removed = messagingFacade.purgeOldGroupMessages(cutoff);
        if (removed > 0) {
            log.info("群聊消息清理：删除 {} 条（早于 {}）", removed, cutoff);
        }
    }

    /** 全量刷新字典 Redis 缓存（保留供手动任务调用） */
    @AllowedJobTarget
    public void refreshDictCache() {
        log.info("开始刷新字典缓存...");
        orgQueryFacade.refreshDictCache();
        log.info("字典缓存刷新完成");
    }

    /** 全量刷新系统配置 Redis 缓存（保留供手动任务调用） */
    @AllowedJobTarget
    public void refreshConfigCache() {
        log.info("开始刷新系统配置缓存...");
        sysConfigCacheFacade.refreshAll();
        log.info("系统配置缓存刷新完成");
    }

    /** 清理超保留期的调度执行日志 */
    @AllowedJobTarget
    public void purgeExpiredJobLogs() {
        log.info("开始清理 {} 天前的调度日志...", jobLogRetentionDays);
        int removed = jobLogService.cleanOlderThan(jobLogRetentionDays);
        log.info("调度日志清理完成，删除 {} 条", removed);
    }

    /** 清理已读且超过保留期的站内通知 */
    @AllowedJobTarget
    public void purgeReadNotices() {
        if (noticeReadRetentionDays <= 0) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(noticeReadRetentionDays);
        int removed = messagingFacade.purgeReadNoticesBefore(cutoff);
        if (removed > 0) {
            log.info("已读通知清理：删除 {} 条（早于 {}）", removed, cutoff);
        }
    }

    /** 彻底删除回收站中超过保留期的工单及其评论、附件 */
    @AllowedJobTarget
    public void purgeTicketRecycleBin() {
        if (ticketRecycleRetentionDays <= 0) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(ticketRecycleRetentionDays);
        int removed = workorderDataPort.purgeExpiredRecycleBin(cutoff);
        if (removed > 0) {
            log.info("工单回收站清理：彻底删除 {} 条（早于 {}）", removed, cutoff);
        }
    }

    /** 彻底删除回收站中超过保留期的文件记录及磁盘文件 */
    @AllowedJobTarget
    public void purgeFileRecycleBin() {
        fileService.purgeExpiredRecycleBin();
    }
}
