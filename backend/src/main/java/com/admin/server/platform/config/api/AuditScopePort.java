package com.admin.server.platform.config.api;

import java.util.List;

/**
 * 审计数据范围契约。
 *
 * <p>登录日志按「本人 + 部门范围」过滤，但范围计算属于身份权限能力。
 * 通过本契约隔离，配置上下文迁入 {@code platform/config} 后不反向依赖
 * {@code platform/iam} 的 SQL 拼接实现。</p>
 */
public interface AuditScopePort {

    /**
     * 当前操作者的数据范围快照（纯结构化数据，不含 SQL）。
     *
     * <p>注意：{@code selfOnly} 与 {@code visibleDeptIds} 可能同时成立（多角色取并集），
     * 判定时不能因为 {@code selfOnly=true} 就忽略部门范围。</p>
     */
    record Scope(boolean all, boolean selfOnly, List<Long> visibleDeptIds, Long userId) {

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

    Scope currentScope();
}
