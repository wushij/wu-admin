package com.admin.server.business.workorder.infrastructure.listener;

import com.admin.server.business.workorder.application.port.NotificationPort;
import com.admin.server.business.workorder.domain.event.ApprovalDecidedEvent;
import com.admin.server.business.workorder.domain.event.ApprovalDeletedEvent;
import com.admin.server.business.workorder.domain.event.ApprovalSubmittedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 审批通知监听器。
 *
 * <p>失败隔离：通知失败只记录告警，不影响审批单已提交/已决策的事实。</p>
 */
@Slf4j
@Component
public class ApprovalNotificationListener {

    private static final String BIZ_TYPE = "APPROVAL";
    private static final String FORM_TYPE_REGISTER = "REGISTER";

    private final NotificationPort notificationPort;

    public ApprovalNotificationListener(NotificationPort notificationPort) {
        this.notificationPort = notificationPort;
    }

    @EventListener
    public void onSubmitted(ApprovalSubmittedEvent event) {
        try {
            if (event.notifyUserIds() == null || event.notifyUserIds().isEmpty()) {
                return;
            }
            String content = "你有新的审批单待处理：" + event.formNo();
            for (Long userId : event.notifyUserIds()) {
                notificationPort.send(new NotificationPort.Message(
                        userId, "审批待处理", content, BIZ_TYPE, event.formId()));
            }
        } catch (RuntimeException ex) {
            log.error("审批提交通知发送失败 formId={}", event.formId(), ex);
        }
    }

    @EventListener
    public void onDecided(ApprovalDecidedEvent event) {
        try {
            if (event.applicantUserId() == null || event.applicantUserId() <= 0) {
                return;
            }
            boolean approved = "APPROVE".equals(event.action());
            String title;
            String content;
            if (FORM_TYPE_REGISTER.equals(event.formType())) {
                title = "注册审核结果";
                content = "你的注册申请已" + (approved ? "通过，现在可以登录" : "被驳回，请联系管理员")
                        + "（" + event.formNo() + "）";
            } else {
                title = "审批结果通知";
                content = "你的审批单已" + (approved ? "通过" : "驳回") + "：" + event.formNo();
            }
            notificationPort.send(new NotificationPort.Message(
                    event.applicantUserId(), title, content, BIZ_TYPE, event.formId()));
        } catch (RuntimeException ex) {
            log.error("审批结果通知发送失败 formId={}", event.formId(), ex);
        }
    }

    @EventListener
    public void onDeleted(ApprovalDeletedEvent event) {
        try {
            notificationPort.deleteByBiz(BIZ_TYPE, event.formId(), event.permanent());
        } catch (RuntimeException ex) {
            log.error("审批单删除后清理通知失败 formId={}", event.formId(), ex);
        }
    }
}
