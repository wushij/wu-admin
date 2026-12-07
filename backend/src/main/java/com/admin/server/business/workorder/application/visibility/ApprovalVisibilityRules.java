package com.admin.server.business.workorder.application.visibility;

import com.admin.server.business.workorder.application.port.ApprovalConfigPort;
import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.domain.model.ApprovalForm;
import com.admin.server.shared.domain.model.Actor;

import java.util.List;

/**
 * 审批单可见性规则。
 *
 * <p><b>与工单的三处差异：</b>
 * <ul>
 *   <li>组织维度看「申请人部门 OR 审批人部门」，不是只看创建人；</li>
 *   <li>注册审核单对具备审核权限的用户整体放行；</li>
 *   <li>没有公海概念。</li>
 * </ul>
 * 因此不能复用 {@code TicketVisibilityRules}。</p>
 */
public class ApprovalVisibilityRules {

    public static final String FORM_TYPE_REGISTER = "REGISTER";
    private static final String SUPER_ADMIN_ROLE = "super_admin";
    private static final String PERMISSION_APPROVE = "system:approval:approve";
    private static final String PERMISSION_QUERY = "system:approval:query";

    private final IdentityPort identityPort;
    private final ApprovalConfigPort approvalConfigPort;

    public ApprovalVisibilityRules(IdentityPort identityPort, ApprovalConfigPort approvalConfigPort) {
        this.identityPort = identityPort;
        this.approvalConfigPort = approvalConfigPort;
    }

    public boolean canSee(ApprovalForm form, Actor actor, DataScopePort.Scope scope) {
        if (form == null || actor == null || actor.userId() == null) {
            return false;
        }
        if (actor.superAdmin()) {
            return true;
        }
        if (isRegisterForm(form) && canHandleRegisterForm(actor.userId())) {
            return true;
        }
        if (actor.is(form.getApplicantUserId()) || actor.is(form.getApproverUserId())) {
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
        // 申请人或审批人任一在可见部门内即可（多角色并集语义，selfOnly 不单独短路）
        Long applicantDeptId = deptIdOf(form.getApplicantUserId());
        Long approverDeptId = deptIdOf(form.getApproverUserId());
        return (applicantDeptId != null && scope.visibleDeptIds().contains(applicantDeptId))
                || (approverDeptId != null && scope.visibleDeptIds().contains(approverDeptId));
    }

    /**
     * 是否具备注册审批单的查看/处理权限：
     * 超管 / 配置的注册审核人 / 拥有审批或查询权限。
     */
    public boolean canHandleRegisterForm(Long userId) {
        if (userId == null || userId <= 0) {
            return false;
        }
        if (identityPort.hasRole(userId, SUPER_ADMIN_ROLE)) {
            return true;
        }
        List<Long> auditorUserIds = approvalConfigPort.registerAuditorUserIds();
        if (auditorUserIds != null && auditorUserIds.contains(userId)) {
            return true;
        }
        return identityPort.hasPermission(userId, PERMISSION_APPROVE)
                || identityPort.hasPermission(userId, PERMISSION_QUERY);
    }

    public boolean isRegisterForm(ApprovalForm form) {
        return form != null && FORM_TYPE_REGISTER.equals(form.getFormType());
    }

    private Long deptIdOf(Long userId) {
        if (userId == null || userId <= 0) {
            return null;
        }
        IdentityPort.UserInfo user = identityPort.getUser(userId);
        return user == null ? null : user.deptId();
    }
}
