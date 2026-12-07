package com.admin.server.platform.config.infrastructure.client;

import com.admin.server.platform.config.api.AuditScopePort;
import com.admin.server.platform.iam.api.DataScopeFacade;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 审计数据范围端口实现（防腐层）。
 *
 * <p>只依赖 {@code platform/iam/api/DataScopeFacade}，不接触 iam 的
 * {@code DataScopeService}。</p>
 */
@Component
public class AuditScopeClient implements AuditScopePort {

    private final DataScopeFacade dataScopeFacade;

    public AuditScopeClient(DataScopeFacade dataScopeFacade) {
        this.dataScopeFacade = dataScopeFacade;
    }

    @Override
    public Scope currentScope() {
        DataScopeFacade.ScopeSnapshot scope = dataScopeFacade.currentScope();
        if (scope == null) {
            return new Scope(false, true, List.of(), null);
        }
        return new Scope(scope.all(), scope.selfOnly(), scope.deptIds(), scope.userId());
    }
}
