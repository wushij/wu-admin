package com.admin.server.platform.iam.api;

import java.time.LocalDateTime;

/**
 * 组织维度统计契约（工作台等场景使用）。
 *
 * <p>统计口径与用户管理/部门管理列表保持一致，调用方无需直接查询
 * {@code sys_user}/{@code sys_dept} 或拼接数据范围条件。</p>
 */
public interface IdentityStatsFacade {

    record UserStats(long activeTotal, long pending, long disabled, long todayNew, long yesterdayNew) {
    }

    record DeptStats(long total, long todayNew, long yesterdayNew) {
    }

    /**
     * 按当前登录用户的数据范围统计用户指标。
     */
    UserStats currentUserStats(LocalDateTime todayStart, LocalDateTime yesterdayStart);

    /**
     * 按当前登录用户的数据范围统计部门指标。
     */
    DeptStats currentDeptStats(LocalDateTime todayStart, LocalDateTime yesterdayStart);
}
