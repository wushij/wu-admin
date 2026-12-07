package com.admin.server.business.workorder.application.visibility;

import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketId;
import com.admin.server.business.workorder.domain.policy.TicketAccessPolicy;
import com.admin.server.shared.domain.model.Actor;

/**
 * 工单可见性规则（角色维度 + 组织维度合并判定）。
 *
 * <p><b>与列表 SQL 逐条对齐：</b>
 * <ul>
 *   <li>超管 → 不加条件；</li>
 *   <li>创建人是自己；</li>
 *   <li>处理人是自己；</li>
 *   <li>公海工单（assignee=0）；</li>
 *   <li>创建人所属部门在可见部门范围内。</li>
 * </ul>
 * 任何一处不一致都会造成「列表看得到、详情 403」或「列表看不到、详情能打开」。</p>
 *
 * <p><b>为什么 {@code selfOnly} 不能单独短路：</b>多角色取并集时，
 * {@code selfOnly=true} 与 {@code visibleDeptIds} 非空可能同时成立，
 * 判定只能看部门集合是否为空，不能因 selfOnly 就提前返回。</p>
 */
public class TicketVisibilityRules {

    private final IdentityPort identityPort;

    public TicketVisibilityRules(IdentityPort identityPort) {
        this.identityPort = identityPort;
    }

    public boolean canSee(Ticket ticket, Actor actor, DataScopePort.Scope scope) {
        if (actor == null || ticket == null) {
            return false;
        }
        // 角色维度先复用领域策略，保证与详情校验同一套口径
        if (TicketAccessPolicy.isVisible(ticket, actor)) {
            return true;
        }
        if (scope == null) {
            return false;
        }
        if (scope.isAll()) {
            return true;
        }
        if (scope.isEmpty()) {
            return false;
        }
        IdentityPort.UserInfo creator = identityPort.getUser(ticket.getCreatorUserId());
        Long creatorDeptId = creator == null ? null : creator.deptId();
        return creatorDeptId != null && scope.visibleDeptIds().contains(creatorDeptId);
    }

    /**
     * 可见部门 ID 列表，供读模型拼 SQL 使用；超管返回 {@code null} 表示不限制。
     */
    public java.util.List<Long> visibleDeptIds(DataScopePort.Scope scope) {
        if (scope == null || scope.isAll()) {
            return null;
        }
        return scope.visibleDeptIds();
    }

    /**
     * 便捷方法：按 id 判断（调用方需先加载聚合）。
     */
    public boolean canSee(TicketId ticketId, Ticket ticket, Actor actor, DataScopePort.Scope scope) {
        return canSee(ticket, actor, scope);
    }
}
