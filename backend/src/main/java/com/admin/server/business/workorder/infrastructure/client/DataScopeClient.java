package com.admin.server.business.workorder.infrastructure.client;

import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.platform.iam.api.DataScopeFacade;
import com.admin.server.shared.domain.model.Actor;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 组织数据范围端口实现（防腐层）。
 *
 * <p>通过底座 {@link DataScopeFacade} 按操作者身份获取结构化数据范围，
 * 不直接依赖 {@code iam} 内部服务，也不依赖线程静态登录态。</p>
 */
@Component
public class DataScopeClient implements DataScopePort {

    private final DataScopeFacade dataScopeFacade;

    public DataScopeClient(DataScopeFacade dataScopeFacade) {
        this.dataScopeFacade = dataScopeFacade;
    }

    @Override
    public Scope currentScope(Actor actor) {
        DataScopeFacade.ScopeSnapshot snapshot = (actor != null && actor.userId() != null)
                ? dataScopeFacade.scopeOfUser(actor.userId())
                : dataScopeFacade.currentScope();
        if (snapshot == null) {
            return new Scope(false, true, List.of(),
                    actor == null ? null : actor.userId(), null);
        }
        return new Scope(snapshot.all(), snapshot.selfOnly(), snapshot.deptIds(),
                snapshot.userId(), snapshot.deptId());
    }
}
