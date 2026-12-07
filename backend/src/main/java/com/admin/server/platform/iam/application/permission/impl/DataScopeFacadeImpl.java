package com.admin.server.platform.iam.application.permission.impl;

import com.admin.server.platform.iam.api.DataScopeFacade;
import com.admin.server.platform.iam.application.permission.DataScopeService;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 组织数据范围契约实现。
 */
@Service
public class DataScopeFacadeImpl implements DataScopeFacade {

    private final DataScopeService dataScopeService;

    public DataScopeFacadeImpl(DataScopeService dataScopeService) {
        this.dataScopeService = dataScopeService;
    }

    @Override
    public ScopeSnapshot currentScope() {
        return toSnapshot(dataScopeService.getCurrentScope(), null);
    }

    @Override
    public ScopeSnapshot scopeOfUser(Long userId) {
        return toSnapshot(dataScopeService.getScopeForUser(userId), userId);
    }

    @Override
    public Long currentDeptId() {
        return dataScopeService.getCurrentDeptId();
    }

    @Override
    public boolean isUserVisible(Long userId) {
        return userId != null && userId > 0 && dataScopeService.isUserVisible(userId);
    }

    private ScopeSnapshot toSnapshot(DataScopeService.DataScopeContext context, Long fallbackUserId) {
        if (context == null) {
            return new ScopeSnapshot(false, true, List.of(), fallbackUserId, null);
        }
        return new ScopeSnapshot(context.all(), context.selfOnly(), context.deptIds(),
                context.userId(), context.deptId());
    }
}
