package com.admin.server.business.workorder.application.command;

import com.admin.server.business.workorder.application.dto.TicketUpdateData;
import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.visibility.TicketVisibilityRules;
import com.admin.server.business.workorder.domain.model.Assignee;
import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketId;
import com.admin.server.business.workorder.domain.model.TicketPriority;
import com.admin.server.business.workorder.domain.repository.TicketRepository;
import com.admin.server.shared.domain.event.DomainEventPublisher;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 编辑工单用例。
 *
 * <p>旧接口一次 PUT 同时改标题、描述、优先级、处理人、截止时间；
 * 领域层拆成 {@code updateContent} 与 {@code reassign} 两个方法，
 * 这里在同一事务内顺序调用，接口契约不变。</p>
 */
@Service
public class TicketUpdateAppService {

    private final TicketRepository ticketRepository;
    private final TicketVisibilityRules visibilityRules;
    private final DataScopePort dataScopePort;
    private final DomainEventPublisher eventPublisher;

    public TicketUpdateAppService(TicketRepository ticketRepository,
                                  TicketVisibilityRules visibilityRules,
                                  DataScopePort dataScopePort,
                                  DomainEventPublisher eventPublisher) {
        this.ticketRepository = ticketRepository;
        this.visibilityRules = visibilityRules;
        this.dataScopePort = dataScopePort;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateTicket(TicketUpdateData data, Actor actor) {
        Ticket ticket = ticketRepository.findById(TicketId.of(data.id()))
                .orElseThrow(() -> new DomainException(404, "工单不存在"));
        assertVisible(ticket, actor);

        ticket.updateContent(
                data.title(),
                data.description(),
                TicketPriority.parseOrDefault(data.priority()),
                data.deadline());

        if (data.assigneeUserId() != null) {
            ticket.reassign(Assignee.of(data.assigneeUserId()), actor.userId());
        }

        ticketRepository.save(ticket);
        eventPublisher.publish(ticket.pullDomainEvents());
    }

    private void assertVisible(Ticket ticket, Actor actor) {
        DataScopePort.Scope scope = dataScopePort.currentScope(actor);
        if (!visibilityRules.canSee(ticket, actor, scope)) {
            throw new DomainException(403, "无权访问该工单");
        }
    }
}
