package com.admin.server.platform.iam.api;

import java.util.List;

/**
 * 组织数据范围契约（供兄弟上下文通过防腐层调用）。
 */
public interface DataScopeFacade {

    /**
     * 当前数据范围快照，纯结构化数据，不暴露 SQL 片段。
     */
    record ScopeSnapshot(boolean all, boolean selfOnly, List<Long> deptIds, Long userId, Long deptId) {
    }

    /**
     * 获取当前登录用户的数据范围快照。
     */
    ScopeSnapshot currentScope();

    /**
     * 按指定用户 ID 计算数据范围快照（不依赖线程登录态）。
     */
    ScopeSnapshot scopeOfUser(Long userId);

    /** 当前登录用户所属部门 ID */
    Long currentDeptId();

    /** 指定用户是否落在当前登录用户的数据范围内 */
    boolean isUserVisible(Long userId);
}
