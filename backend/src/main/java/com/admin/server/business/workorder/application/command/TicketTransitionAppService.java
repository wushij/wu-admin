package com.admin.server.business.workorder.application.command;

import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.application.port.NotificationPort;
import com.admin.server.business.workorder.application.visibility.TicketVisibilityRules;
import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketId;
import com.admin.server.business.workorder.domain.model.TicketStatus;
import com.admin.server.business.workorder.domain.policy.TicketAccessPolicy;
import com.admin.server.business.workorder.domain.repository.TicketRepository;
import com.admin.server.shared.domain.event.DomainEventPublisher;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工单状态流转用例。
 *
 * <p>流转合法性由领域层的 {@code TicketTransitionPolicy} 裁决；
 * 同状态重复提交视为幂等，不写库。</p>
 */
@Service
public class TicketTransitionAppService {

    private static final String TRANSITION_PERMISSION = "system:ticket:transition";

    private final TicketRepository ticketRepository;
    private final IdentityPort identityPort;
    private final NotificationPort notificationPort;
    private final TicketVisibilityRules visibilityRules;
    private final DataScopePort dataScopePort;
    private final DomainEventPublisher eventPublisher;

    public TicketTransitionAppService(TicketRepository ticketRepository,
                                      IdentityPort identityPort,
                                      NotificationPort notificationPort,
                                      TicketVisibilityRules visibilityRules,
                                      DataScopePort dataScopePort,
                                      DomainEventPublisher eventPublisher) {
        this.ticketRepository = ticketRepository;
        this.identityPort = identityPort;
        this.notificationPort = notificationPort;
        this.visibilityRules = visibilityRules;
        this.dataScopePort = dataScopePort;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(rollbackFor = Exception.class)
    public void transitStatus(Long ticketId, String targetStatus, Actor actor) {
        Ticket ticket = ticketRepository.findById(TicketId.of(ticketId))
                .orElseThrow(() -> new DomainException(404, "工单不存在"));

        DataScopePort.Scope scope = dataScopePort.currentScope(actor);
        if (!visibilityRules.canSee(ticket, actor, scope)) {
            throw new DomainException(403, "无权访问该工单");
        }
        boolean hasTransitionPermission = identityPort.hasPermission(actor.userId(), TRANSITION_PERMISSION);
        TicketAccessPolicy.assertCanTransition(ticket, actor, hasTransitionPermission);

        boolean changed = ticket.transitTo(TicketStatus.parse(targetStatus), actor.userId());
        if (changed) {
            ticketRepository.save(ticket);
            eventPublisher.publish(ticket.pullDomainEvents());
        }
        // 与旧实现一致：无论是否发生状态变化，都标记该工单通知为已读
        notificationPort.markRead(actor.userId(), "TICKET", ticketId);
    }
}
