package com.admin.server.business.workorder.application.command;

import com.admin.server.business.workorder.application.dto.TicketCreateData;
import com.admin.server.business.workorder.domain.event.TicketCreatedEvent;
import com.admin.server.business.workorder.domain.model.Assignee;
import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketPriority;
import com.admin.server.business.workorder.domain.repository.TicketRepository;
import com.admin.server.business.workorder.domain.service.TicketNoGenerator;
import com.admin.server.shared.domain.event.DomainEventPublisher;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 创建工单用例。
 *
 * <p>事务边界在本方法；外部副作用（站内通知）由监听 {@link TicketCreatedEvent} 的
 * 监听器在事务提交后执行，不阻塞业务事务。</p>
 */
@Service
public class TicketCreateAppService {

    private final TicketRepository ticketRepository;
    private final TicketNoGenerator ticketNoGenerator;
    private final DomainEventPublisher eventPublisher;

    public TicketCreateAppService(TicketRepository ticketRepository,
                                  TicketNoGenerator ticketNoGenerator,
                                  DomainEventPublisher eventPublisher) {
        this.ticketRepository = ticketRepository;
        this.ticketNoGenerator = ticketNoGenerator;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createTicket(TicketCreateData data, Actor actor) {
        if (data.assigneeUserId() == null) {
            throw new DomainException(400, "请选择处理人");
        }
        Ticket ticket = Ticket.create(
                ticketNoGenerator.next(),
                data.title(),
                data.description(),
                TicketPriority.parseOrDefault(data.priority()),
                actor.userId(),
                Assignee.of(data.assigneeUserId()),
                data.deadline());

        Ticket saved = ticketRepository.save(ticket);

        // 创建事件在持久化回填主键后由聚合根登记，与其他状态变更事件统一走 pullDomainEvents 发布
        saved.registerCreatedEvent();
        eventPublisher.publish(saved.pullDomainEvents());
        return saved.getId().value();
    }
}
