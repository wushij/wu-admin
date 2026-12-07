package com.admin.server.business.workorder.domain.model;

import com.admin.server.business.workorder.domain.event.TicketAssigneeChangedEvent;
import com.admin.server.business.workorder.domain.event.TicketCreatedEvent;
import com.admin.server.business.workorder.domain.event.TicketStatusChangedEvent;
import com.admin.server.business.workorder.domain.model.shared.DocumentStatus;
import com.admin.server.business.workorder.domain.policy.TicketTransitionPolicy;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.AggregateRoot;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 工单聚合根。
 *
 * <p><b>不变量：</b>
 * <ul>
 *   <li>标题非空且不超过 100 字；</li>
 *   <li>初始状态为 {@link TicketStatus#OPEN}；</li>
 *   <li>不能把工单指派给自己（全员公海除外）；</li>
 *   <li>状态流转必须经过 {@link TicketTransitionPolicy} 校验；</li>
 *   <li>{@code closedTime} 与状态严格一致：终态写入、重新打开清空。</li>
 * </ul>
 *
 * <p><b>零框架依赖：</b>本类可直接 {@code new} 出来写单测，不需要 Spring 容器。</p>
 */
public class Ticket extends AggregateRoot {

    private static final int TITLE_MAX_LENGTH = 100;

    private TicketId id;
    private TicketNo ticketNo;
    private String title;
    private String description;
    private TicketPriority priority;
    private TicketStatus status;
    private Long creatorUserId;
    private Assignee assignee;
    private LocalDateTime deadline;
    private LocalDateTime closedTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    private long version;

    private Ticket() {
    }

    /**
     * 创建新工单。
     *
     * <p>创建时聚合尚无主键，创建事件由应用层在持久化回填主键后调用
     * {@link #registerCreatedEvent()} 登记，避免事件里出现空 id。</p>
     */
    public static Ticket create(TicketNo ticketNo, String title, String description,
                                TicketPriority priority, Long creatorUserId,
                                Assignee assignee, LocalDateTime deadline) {
        if (creatorUserId == null || creatorUserId <= 0) {
            throw new DomainException(400, "创建人不能为空");
        }
        if (assignee == null) {
            throw new DomainException(400, "请选择处理人");
        }
        assignee.assertNotSelf(creatorUserId);

        Ticket ticket = new Ticket();
        ticket.ticketNo = Objects.requireNonNull(ticketNo, "工单编号不能为空");
        ticket.creatorUserId = creatorUserId;
        ticket.assignee = assignee;
        ticket.status = TicketStatus.OPEN;
        ticket.applyContent(title, description, priority, deadline);
        return ticket;
    }

    /**
     * 登记工单创建事件。
     *
     * <p>必须在仓储持久化回填主键后由应用层调用：创建瞬间聚合尚无 id，
     * 事件里不能出现空 id。与其他状态变更事件统一走聚合根登记，
     * 由应用层 {@code pullDomainEvents()} 统一发布。</p>
     */
    public void registerCreatedEvent() {
        if (id == null) {
            throw new DomainException(500, "工单创建事件必须在持久化回填主键后登记");
        }
        registerEvent(new TicketCreatedEvent(
                id.value(), ticketNo.value(), title, creatorUserId, assignee.userId(), LocalDateTime.now()));
    }

    /**
     * 从持久化状态重建聚合。
     *
     * <p>仅允许仓储实现调用，重建过程不登记任何领域事件。</p>
     */
    public static Ticket restore(TicketId id, TicketNo ticketNo, String title, String description,
                                 TicketPriority priority, TicketStatus status, Long creatorUserId,
                                 Assignee assignee, LocalDateTime deadline, LocalDateTime closedTime,
                                 LocalDateTime createTime, LocalDateTime updateTime, long version) {
        Ticket ticket = new Ticket();
        ticket.id = id;
        ticket.ticketNo = ticketNo;
        ticket.title = title;
        ticket.description = description;
        ticket.priority = priority;
        ticket.status = status;
        ticket.creatorUserId = creatorUserId;
        ticket.assignee = assignee;
        ticket.deadline = deadline;
        ticket.closedTime = closedTime;
        ticket.createTime = createTime;
        ticket.updateTime = updateTime;
        ticket.version = version;
        return ticket;
    }

    /**
     * 编辑工单内容。已关闭的工单只读。
     */
    public void updateContent(String title, String description, TicketPriority priority, LocalDateTime deadline) {
        if (status.isTerminal()) {
            throw new DomainException(400, "已关闭的工单不可编辑");
        }
        applyContent(title, description, priority, deadline);
    }

    /**
     * 变更处理人。处理人未变则短路返回，不登记事件。
     */
    public void reassign(Assignee newAssignee, Long actorUserId) {
        if (status.isTerminal()) {
            throw new DomainException(400, "已关闭的工单不可变更处理人");
        }
        if (newAssignee == null) {
            throw new DomainException(400, "请选择处理人");
        }
        if (Objects.equals(this.assignee.userId(), newAssignee.userId())) {
            return;
        }
        newAssignee.assertNotSelf(actorUserId);
        Assignee oldAssignee = this.assignee;
        this.assignee = newAssignee;
        registerEvent(new TicketAssigneeChangedEvent(
                id == null ? null : id.value(),
                ticketNo.value(),
                title,
                oldAssignee.userId(),
                newAssignee.userId(),
                actorUserId,
                LocalDateTime.now()));
    }

    /**
     * 状态流转。
     *
     * @return {@code true} 表示状态已变更；{@code false} 表示重复提交同一状态（幂等）
     */
    public boolean transitTo(TicketStatus target, Long actorUserId) {
        if (target == null) {
            throw new DomainException(400, "目标状态不能为空");
        }
        if (status == target) {
            return false;
        }
        TicketTransitionPolicy.INSTANCE.assertCanTransit(status, target);

        DocumentStatus from = status;
        this.status = target;
        // 终态写入关闭时间，重新打开必须清空，避免「未关闭但有结案时间」的脏数据
        this.closedTime = target.isTerminal() ? LocalDateTime.now() : null;
        registerEvent(new TicketStatusChangedEvent(
                id == null ? null : id.value(),
                from.name(),
                target.name(),
                actorUserId,
                LocalDateTime.now()));
        return true;
    }

    /**
     * 标记删除，由应用层发布 {@code TicketDeletedEvent}。
     */
    public void markDeleted(boolean permanent, Long actorUserId) {
        registerEvent(new com.admin.server.business.workorder.domain.event.TicketDeletedEvent(
                id == null ? null : id.value(),
                permanent,
                actorUserId,
                LocalDateTime.now()));
    }

    /**
     * 是否逾期：有截止时间、未进入终态、已过截止时间。
     */
    public boolean isOverdue() {
        return deadline != null && status != null && !status.isTerminal()
                && LocalDateTime.now().isAfter(deadline);
    }

    /**
     * 持久化后回填主键与版本号。
     */
    public void markPersisted(Long persistedId, long persistedVersion) {
        this.id = TicketId.of(persistedId);
        this.version = persistedVersion;
    }

    /**
     * 持久化后回填版本号（更新场景）。
     */
    public void refreshVersion(long newVersion) {
        this.version = newVersion;
    }

    private void applyContent(String title, String description, TicketPriority priority, LocalDateTime deadline) {
        if (title == null || title.isBlank()) {
            throw new DomainException(400, "工单标题不能为空");
        }
        String trimmed = title.trim();
        if (trimmed.length() > TITLE_MAX_LENGTH) {
            throw new DomainException(400, "工单标题不能超过 " + TITLE_MAX_LENGTH + " 字");
        }
        this.title = trimmed;
        this.description = description;
        this.priority = priority == null ? TicketPriority.MEDIUM : priority;
        this.deadline = deadline;
    }

    // ---- 只读访问器 ----

    public TicketId getId() {
        return id;
    }

    public TicketNo getTicketNo() {
        return ticketNo;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public TicketPriority getPriority() {
        return priority;
    }

    public TicketStatus getStatus() {
        return status;
    }

    public Long getCreatorUserId() {
        return creatorUserId;
    }

    public Assignee getAssignee() {
        return assignee;
    }

    public LocalDateTime getDeadline() {
        return deadline;
    }

    public LocalDateTime getClosedTime() {
        return closedTime;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public LocalDateTime getUpdateTime() {
        return updateTime;
    }

    public long getVersion() {
        return version;
    }
}
