package com.admin.server.business.workorder.application.port;

import com.admin.server.shared.domain.model.Actor;

import java.util.List;

/**
 * 组织数据范围端口。
 *
 * <p><b>只暴露部门维度，不返回 SQL 片段。</b>部门数量有限（通常几十个），
 * 而「部门下的用户 ID」可能成千上万，不适合在应用层传递；SQL 翻译下沉到
 * {@code infrastructure/persistence/query}。</p>
 */
public interface DataScopePort {

    /**
     * 当前操作者的数据范围快照。
     *
     * <p>注意：{@code selfOnly} 与 {@code visibleDeptIds} 可能同时成立（多角色取并集），
     * 判定时不能因为 {@code selfOnly=true} 就忽略部门范围。</p>
     */
    record Scope(boolean all, boolean selfOnly, List<Long> visibleDeptIds, Long userId, Long deptId) {

        public boolean isAll() {
            return all;
        }

        public boolean isSelfOnly() {
            return selfOnly;
        }

        public boolean isEmpty() {
            return visibleDeptIds == null || visibleDeptIds.isEmpty();
        }
    }

    Scope currentScope(Actor actor);
}
