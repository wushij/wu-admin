package com.admin.server.business.workorder.infrastructure.listener;

import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.application.port.NotificationPort;
import com.admin.server.business.workorder.domain.event.TicketAssigneeChangedEvent;
import com.admin.server.business.workorder.domain.event.TicketCreatedEvent;
import com.admin.server.business.workorder.domain.event.TicketDeletedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 工单通知监听器。
 *
 * <p><b>失败隔离：</b>事件在事务提交后投递，此时业务已经落库，
 * 通知失败只记录告警，不能影响工单已创建/已变更的事实。</p>
 *
 * <p><b>为什么用普通 {@code @EventListener}：</b>{@code SpringDomainEventPublisher}
 * 已经保证事务提交后才投递，监听器不再叠加 {@code @TransactionalEventListener}，
 * 否则会出现「事务已提交、监听器判定无活动事务而不执行」的问题。</p>
 */
@Slf4j
@Component
public class TicketNotificationListener {

    private static final String BIZ_TYPE = "TICKET";

    private final NotificationPort notificationPort;
    private final IdentityPort identityPort;

    public TicketNotificationListener(NotificationPort notificationPort, IdentityPort identityPort) {
        this.notificationPort = notificationPort;
        this.identityPort = identityPort;
    }

    @EventListener
    public void onCreated(TicketCreatedEvent event) {
        try {
            if (isAllUsers(event.assigneeUserId())) {
                notifyAllUsers("工单全员通知", "你收到一条全员工单通知", event.ticketId(), event.ticketNo(), event.title());
                return;
            }
            notificationPort.send(new NotificationPort.Message(
                    event.assigneeUserId(),
                    "工单分配通知",
                    "工单已分配给你：" + event.ticketNo() + " - " + event.title(),
                    BIZ_TYPE,
                    event.ticketId()));
        } catch (RuntimeException ex) {
            log.error("工单创建通知发送失败 ticketId={}", event.ticketId(), ex);
        }
    }

    @EventListener
    public void onAssigneeChanged(TicketAssigneeChangedEvent event) {
        try {
            if (isAllUsers(event.newAssigneeUserId())) {
                notifyAllUsers("工单全员通知", "一条工单已更新为全员通知",
                        event.ticketId(), event.ticketNo(), event.title());
                return;
            }
            if (event.oldAssigneeUserId() != null
                    && event.oldAssigneeUserId().equals(event.newAssigneeUserId())) {
                return;
            }
            notificationPort.send(new NotificationPort.Message(
                    event.newAssigneeUserId(),
                    "工单分配通知",
                    "工单处理人已变更，请及时跟进：" + event.ticketNo() + " - " + event.title(),
                    BIZ_TYPE,
                    event.ticketId()));
        } catch (RuntimeException ex) {
            log.error("工单处理人变更通知发送失败 ticketId={}", event.ticketId(), ex);
        }
    }

    @EventListener
    public void onDeleted(TicketDeletedEvent event) {
        try {
            notificationPort.deleteByBiz(BIZ_TYPE, event.ticketId(), event.permanent());
        } catch (RuntimeException ex) {
            log.error("工单删除后清理通知失败 ticketId={}", event.ticketId(), ex);
        }
    }

    private void notifyAllUsers(String title, String contentPrefix, Long ticketId,
                                String ticketNo, String ticketTitle) {
        List<IdentityPort.UserInfo> users = identityPort.listEnabledUsers();
        if (users.isEmpty()) {
            return;
        }
        String content = contentPrefix + "：" + ticketNo + " - " + ticketTitle;
        List<NotificationPort.Message> messages = users.stream()
                .filter(u -> u.id() != null && u.id() > 0)
                .map(u -> new NotificationPort.Message(u.id(), title, content, BIZ_TYPE, ticketId))
                .toList();
        notificationPort.sendBatch(messages);
    }

    private boolean isAllUsers(Long userId) {
        return userId != null && userId == 0L;
    }
}
