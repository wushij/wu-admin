package com.admin.server.platform.support.application.file.support;

import com.admin.server.platform.iam.api.DataScopeFacade;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 文件模块的数据范围条件拼接工具。
 *
 * <p>数据范围快照由 iam 的 {@link DataScopeFacade} 提供，本类只负责把快照
 * 翻译成 support 自己 PO 字段上的查询条件，避免依赖 iam 的 Mapper 或 Service。</p>
 */
public final class FileDataScopeSupport {

    private FileDataScopeSupport() {
    }

    public static <T> void applyDeptIdScope(LambdaQueryWrapper<T> wrapper,
                                            SFunction<T, ?> deptIdColumn,
                                            DataScopeFacade.ScopeSnapshot scope) {
        if (scope == null || scope.all()) {
            return;
        }
        Set<Long> ids = new LinkedHashSet<>(scope.deptIds());
        if (scope.selfOnly() && scope.deptId() != null) {
            ids.add(scope.deptId());
        }
        if (ids.isEmpty()) {
            wrapper.eq(deptIdColumn, -1L);
        } else {
            wrapper.in(deptIdColumn, ids);
        }
    }
}
