package com.admin.server.business.workorder.domain.policy;

import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketStatus;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;

/**
 * 工单访问控制策略（只判断角色维度）。
 *
 * <p>组织数据范围依赖用户与部门信息，属于应用层关注点，
 * 由 {@code TicketVisibilityRules} 叠加判断，避免领域层依赖 SQL 或部门表。</p>
 */
public final class TicketAccessPolicy {

    private TicketAccessPolicy() {
    }

    /**
     * 角色维度是否可见：超管 / 创建人 / 处理人 / 公海工单，四者其一。
     *
     * <p>只判断角色，不判断组织范围；组织维度由应用层
     * {@code TicketVisibilityRules} 叠加。</p>
     */
    public static boolean isVisible(Ticket ticket, Actor actor) {
        if (ticket == null || actor == null || actor.userId() == null) {
            return false;
        }
        if (actor.superAdmin()) {
            return true;
        }
        if (actor.is(ticket.getCreatorUserId())) {
            return true;
        }
        if (ticket.getAssignee() != null && ticket.getAssignee().isAssignedTo(actor.userId())) {
            return true;
        }
        return ticket.getAssignee() != null && ticket.getAssignee().isAllUsers();
    }

    /**
     * 可见性：超管 / 创建人 / 处理人 / 公海工单，四者其一。
     */
    public static void assertVisible(Ticket ticket, Actor actor) {
        if (ticket == null) {
            throw new DomainException(404, "工单不存在");
        }
        if (actor == null || actor.userId() == null) {
            throw new DomainException(401, "登录已过期，请重新登录");
        }
        if (!isVisible(ticket, actor)) {
            throw new DomainException(403, "无权访问该工单");
        }
    }

    /**
     * 流转权：超管 / 拥有流转权限码 / 处理人本人。
     */
    public static void assertCanTransition(Ticket ticket, Actor actor, boolean hasTransitionPermission) {
        if (actor == null) {
            throw new DomainException(401, "登录已过期，请重新登录");
        }
        if (actor.superAdmin() || hasTransitionPermission) {
            return;
        }
        if (ticket.getAssignee() != null && ticket.getAssignee().isAssignedTo(actor.userId())) {
            return;
        }
        throw new DomainException(403, "仅可流转分配给自己的工单");
    }

    /**
     * 可编辑性：已关闭只读。
     */
    public static void assertEditable(TicketStatus status) {
        if (status != null && status.isTerminal()) {
            throw new DomainException(400, "已关闭的工单不可编辑");
        }
    }
}
