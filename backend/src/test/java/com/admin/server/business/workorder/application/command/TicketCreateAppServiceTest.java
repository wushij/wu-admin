package com.admin.server.business.workorder.application.command;

import com.admin.server.business.workorder.application.dto.TicketCreateData;
import com.admin.server.business.workorder.domain.event.TicketCreatedEvent;
import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketNo;
import com.admin.server.business.workorder.domain.repository.TicketRepository;
import com.admin.server.business.workorder.domain.service.TicketNoGenerator;
import com.admin.server.shared.domain.event.DomainEvent;
import com.admin.server.shared.domain.event.DomainEventPublisher;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("TicketCreateAppService")
class TicketCreateAppServiceTest {

    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private TicketNoGenerator ticketNoGenerator;
    @Mock
    private DomainEventPublisher eventPublisher;

    @InjectMocks
    private TicketCreateAppService service;

    private final Actor actor = new Actor(10L, "zhangsan", "张三", false);

    @Test
    @DisplayName("创建成功：持久化后发布创建事件")
    void createTicket_persistsAndPublishesEvent() {
        when(ticketNoGenerator.next()).thenReturn(TicketNo.of("TK20261206001"));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(inv -> {
            Ticket ticket = inv.getArgument(0);
            ticket.markPersisted(100L, 0L);
            return ticket;
        });

        Long id = service.createTicket(
                new TicketCreateData("网络故障", "无法上网", "HIGH", 20L, null), actor);

        assertEquals(100L, id);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<DomainEvent>> captor = ArgumentCaptor.forClass(List.class);
        verify(eventPublisher).publish(captor.capture());
        TicketCreatedEvent event = (TicketCreatedEvent) captor.getValue().get(0);
        assertEquals(100L, event.ticketId());
        assertEquals("TK20261206001", event.ticketNo());
        assertEquals(20L, event.assigneeUserId());
    }

    @Test
    @DisplayName("创建失败：未选择处理人不落库")
    void createTicket_rejectsMissingAssignee() {
        DomainException ex = assertThrows(DomainException.class, () -> service.createTicket(
                new TicketCreateData("网络故障", null, "HIGH", null, null), actor));

        assertEquals(400, ex.getCode());
        verify(ticketRepository, never()).save(any());
        verify(eventPublisher, never()).publish(any(com.admin.server.shared.domain.event.DomainEvent.class));
    }

    @Test
    @DisplayName("创建失败：自派单不落库")
    void createTicket_rejectsSelfAssignee() {
        when(ticketNoGenerator.next()).thenReturn(TicketNo.of("TK20261206001"));

        DomainException ex = assertThrows(DomainException.class, () -> service.createTicket(
                new TicketCreateData("网络故障", null, "HIGH", 10L, null), actor));

        assertTrue(ex.getMessage().contains("不能选择自己"));
        verify(ticketRepository, never()).save(any());
    }
}
