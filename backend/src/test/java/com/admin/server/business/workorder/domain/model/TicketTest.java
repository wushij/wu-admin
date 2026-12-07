package com.admin.server.business.workorder.domain.model;

import com.admin.server.business.workorder.domain.event.TicketAssigneeChangedEvent;
import com.admin.server.business.workorder.domain.event.TicketStatusChangedEvent;
import com.admin.server.shared.domain.event.DomainEvent;
import com.admin.server.shared.domain.exception.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 工单聚合根单测。
 *
 * <p>本测试不启动 Spring 容器、不 mock 任何框架，直接 {@code new} 聚合根验证业务不变量，
 * 是「领域层可脱离框架单测」的验收样例。</p>
 */
@DisplayName("Ticket 聚合根")
class TicketTest {

    private static final long CREATOR = 10L;
    private static final long ASSIGNEE = 20L;

    private Ticket newTicket() {
        return Ticket.create(TicketNo.of("TK20261206001"), "网络故障", "无法上网",
                TicketPriority.HIGH, CREATOR, Assignee.of(ASSIGNEE), null);
    }

    @Test
    @DisplayName("创建：初始状态为待处理")
    void create_initialStatusOpen() {
        Ticket ticket = newTicket();
        assertEquals(TicketStatus.OPEN, ticket.getStatus());
        assertNull(ticket.getClosedTime());
        assertNull(ticket.getId());
    }

    @Test
    @DisplayName("创建：标题为空抛 400")
    void create_rejectsBlankTitle() {
        DomainException ex = assertThrows(DomainException.class, () -> Ticket.create(
                TicketNo.of("TK1"), "  ", null, TicketPriority.LOW, CREATOR, Assignee.of(ASSIGNEE), null));
        assertEquals(400, ex.getCode());
    }

    @Test
    @DisplayName("创建：不能把自己设为处理人")
    void create_rejectsSelfAssignee() {
        DomainException ex = assertThrows(DomainException.class, () -> Ticket.create(
                TicketNo.of("TK1"), "标题", null, TicketPriority.LOW, CREATOR, Assignee.of(CREATOR), null));
        assertTrue(ex.getMessage().contains("不能选择自己"));
    }

    @Test
    @DisplayName("创建：全员公海不受自派单约束")
    void create_allowsPublicPool() {
        Ticket ticket = Ticket.create(TicketNo.of("TK1"), "标题", null,
                TicketPriority.LOW, CREATOR, Assignee.allUsers(), null);
        assertTrue(ticket.getAssignee().isAllUsers());
    }

    @Test
    @DisplayName("流转：合法流转并登记事件")
    void transit_registersEvent() {
        Ticket ticket = newTicket();
        ticket.markPersisted(1L, 0L);

        boolean changed = ticket.transitTo(TicketStatus.IN_PROGRESS, ASSIGNEE);

        assertTrue(changed);
        assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());
        List<DomainEvent> events = ticket.pullDomainEvents();
        assertEquals(1, events.size());
        assertTrue(events.get(0) instanceof TicketStatusChangedEvent);
    }

    @Test
    @DisplayName("流转：同状态重复提交幂等，不登记事件")
    void transit_sameStatusIsIdempotent() {
        Ticket ticket = newTicket();
        ticket.markPersisted(1L, 0L);

        boolean changed = ticket.transitTo(TicketStatus.OPEN, ASSIGNEE);

        assertFalse(changed);
        assertTrue(ticket.pullDomainEvents().isEmpty());
    }

    @Test
    @DisplayName("流转：逆向流转（已关闭 -> 已解决）被拒绝")
    void transit_rejectsReverseTransition() {
        Ticket ticket = newTicket();
        ticket.markPersisted(1L, 0L);
        ticket.transitTo(TicketStatus.CLOSED, ASSIGNEE);
        ticket.pullDomainEvents();

        DomainException ex = assertThrows(DomainException.class,
                () -> ticket.transitTo(TicketStatus.RESOLVED, ASSIGNEE));

        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("不允许"));
        assertEquals(TicketStatus.CLOSED, ticket.getStatus());
    }

    @Test
    @DisplayName("流转：关闭写入 closedTime，重新打开清空")
    void transit_syncsClosedTime() {
        Ticket ticket = newTicket();
        ticket.markPersisted(1L, 0L);

        ticket.transitTo(TicketStatus.CLOSED, ASSIGNEE);
        assertNotNull(ticket.getClosedTime());

        ticket.transitTo(TicketStatus.OPEN, ASSIGNEE);
        assertNull(ticket.getClosedTime());
    }

    @Test
    @DisplayName("编辑：已关闭工单只读")
    void updateContent_rejectsClosedTicket() {
        Ticket ticket = newTicket();
        ticket.markPersisted(1L, 0L);
        ticket.transitTo(TicketStatus.CLOSED, ASSIGNEE);

        DomainException ex = assertThrows(DomainException.class,
                () -> ticket.updateContent("新标题", null, TicketPriority.LOW, null));
        assertEquals(400, ex.getCode());
    }

    @Test
    @DisplayName("指派：变更处理人登记事件")
    void reassign_registersEvent() {
        Ticket ticket = newTicket();
        ticket.markPersisted(1L, 0L);

        ticket.reassign(Assignee.of(30L), CREATOR);

        assertEquals(30L, ticket.getAssignee().userId());
        List<DomainEvent> events = ticket.pullDomainEvents();
        assertEquals(1, events.size());
        TicketAssigneeChangedEvent event = (TicketAssigneeChangedEvent) events.get(0);
        assertEquals(ASSIGNEE, event.oldAssigneeUserId());
        assertEquals(30L, event.newAssigneeUserId());
    }

    @Test
    @DisplayName("指派：处理人未变不登记事件")
    void reassign_sameAssigneeNoEvent() {
        Ticket ticket = newTicket();
        ticket.markPersisted(1L, 0L);

        ticket.reassign(Assignee.of(ASSIGNEE), CREATOR);

        assertTrue(ticket.pullDomainEvents().isEmpty());
    }

    @Test
    @DisplayName("指派：不能改派给自己")
    void reassign_rejectsSelf() {
        Ticket ticket = newTicket();
        ticket.markPersisted(1L, 0L);

        DomainException ex = assertThrows(DomainException.class,
                () -> ticket.reassign(Assignee.of(CREATOR), CREATOR));
        assertTrue(ex.getMessage().contains("不能选择自己"));
    }

    @Test
    @DisplayName("逾期：有截止时间且未终态才算逾期")
    void isOverdue() {
        Ticket overdue = Ticket.create(TicketNo.of("TK1"), "标题", null, TicketPriority.LOW,
                CREATOR, Assignee.of(ASSIGNEE), LocalDateTime.now().minusDays(1));
        assertTrue(overdue.isOverdue());

        overdue.markPersisted(1L, 0L);
        overdue.transitTo(TicketStatus.CLOSED, ASSIGNEE);
        assertFalse(overdue.isOverdue());
    }

    @Test
    @DisplayName("重建：从持久化状态恢复且不登记事件")
    void restore_doesNotRegisterEvent() {
        LocalDateTime now = LocalDateTime.now();
        Ticket ticket = Ticket.restore(TicketId.of(1L), TicketNo.of("TK20261206001"), "网络故障",
                "无法上网", TicketPriority.HIGH, TicketStatus.IN_PROGRESS, CREATOR,
                Assignee.of(ASSIGNEE), null, null, now, now, 3L);

        assertEquals(TicketId.of(1L), ticket.getId());
        assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());
        assertEquals(3L, ticket.getVersion());
        assertTrue(ticket.pullDomainEvents().isEmpty());
    }

    @Test
    @DisplayName("持久化：回填主键与版本号，刷新版本号")
    void markPersisted_and_refreshVersion() {
        Ticket ticket = newTicket();

        ticket.markPersisted(99L, 1L);
        assertEquals(TicketId.of(99L), ticket.getId());
        assertEquals(1L, ticket.getVersion());

        ticket.refreshVersion(5L);
        assertEquals(5L, ticket.getVersion());
    }

    @Test
    @DisplayName("删除：标记删除并登记删除事件")
    void markDeleted_registersEvent() {
        Ticket ticket = newTicket();
        ticket.markPersisted(7L, 0L);

        ticket.markDeleted(true, CREATOR);

        List<DomainEvent> events = ticket.pullDomainEvents();
        assertEquals(1, events.size());
        assertTrue(events.get(0) instanceof com.admin.server.business.workorder.domain.event.TicketDeletedEvent);
    }
}
