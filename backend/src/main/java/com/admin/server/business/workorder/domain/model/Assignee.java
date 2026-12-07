package com.admin.server.business.workorder.domain.model;

import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.ValueObject;

/**
 * 工单处理人值对象。
 *
 * <p>收敛两个业务规则：
 * <ul>
 *   <li>魔法值 {@code 0} 表示「全员公海」，任何有流转权限的人都能处理；</li>
 *   <li>禁止把工单指派给自己。</li>
 * </ul>
 */
public record Assignee(Long userId) implements ValueObject {

    /** 全员公海的处理人标识 */
    public static final long ALL_USERS = 0L;

    public Assignee {
        if (userId == null || userId < 0) {
            throw new DomainException(400, "处理人不合法");
        }
    }

    public static Assignee of(Long userId) {
        return new Assignee(userId);
    }

    public static Assignee allUsers() {
        return new Assignee(ALL_USERS);
    }

    public boolean isAllUsers() {
        return userId == ALL_USERS;
    }

    public boolean isAssignedTo(Long otherUserId) {
        return !isAllUsers() && otherUserId != null && userId.equals(otherUserId);
    }

    /**
     * 校验不能把自己设为处理人。全员公海不适用此约束。
     */
    public void assertNotSelf(Long actorUserId) {
        if (isAllUsers() || actorUserId == null) {
            return;
        }
        if (userId.equals(actorUserId)) {
            throw new DomainException(400, "不能选择自己作为处理人");
        }
    }
}
