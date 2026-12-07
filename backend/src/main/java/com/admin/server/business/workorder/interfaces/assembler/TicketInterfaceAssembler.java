package com.admin.server.business.workorder.interfaces.assembler;

import com.admin.server.business.workorder.application.dto.TicketCreateData;
import com.admin.server.business.workorder.application.dto.TicketPageCriteria;
import com.admin.server.business.workorder.application.dto.TicketUpdateData;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.interfaces.dto.command.TicketCreateCommand;
import com.admin.server.business.workorder.interfaces.dto.command.TicketUpdateCommand;
import com.admin.server.business.workorder.interfaces.dto.query.TicketPageQuery;
import com.admin.server.common.core.PageParam;
import com.admin.server.framework.security.core.service.SecurityUtils;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;
import org.springframework.stereotype.Component;

/**
 * 接口层装配器：Command/Query → 应用层入参，登录态 → {@link Actor}。
 */
@Component
public class TicketInterfaceAssembler {

    private static final String SUPER_ADMIN_ROLE = "super_admin";

    private final IdentityPort identityPort;

    public TicketInterfaceAssembler(IdentityPort identityPort) {
        this.identityPort = identityPort;
    }

    /**
     * 从登录态装配当前操作者。
     */
    public Actor currentActor() {
        Long userId = SecurityUtils.getLoginUserIdOrZero();
        if (userId == null || userId <= 0) {
            throw new DomainException(401, "登录已过期，请重新登录");
        }
        boolean superAdmin = identityPort.hasRole(userId, SUPER_ADMIN_ROLE);
        return new Actor(userId, null, null, superAdmin);
    }

    public TicketCreateData toCreateData(TicketCreateCommand command) {
        return new TicketCreateData(
                command.getTitle(),
                command.getDescription(),
                command.getPriority(),
                command.getAssigneeUserId(),
                command.getDeadline());
    }

    public TicketUpdateData toUpdateData(TicketUpdateCommand command) {
        return new TicketUpdateData(
                command.getId(),
                command.getTitle(),
                command.getDescription(),
                command.getPriority(),
                command.getAssigneeUserId(),
                command.getDeadline());
    }

    public TicketPageCriteria toPageCriteria(PageParam pageParam, TicketPageQuery query) {
        return new TicketPageCriteria(
                pageParam == null ? 1 : pageParam.getPageNo(),
                pageParam == null ? 10 : pageParam.getPageSize(),
                query == null ? null : query.getTitle(),
                query == null ? null : query.getStatus(),
                query == null ? null : query.getPriority(),
                query == null ? null : query.getAssigneeUserId(),
                false,
                null,
                null);
    }

    public TicketPageCriteria toRecycleCriteria(PageParam pageParam, TicketPageQuery query) {
        return new TicketPageCriteria(
                pageParam == null ? 1 : pageParam.getPageNo(),
                pageParam == null ? 10 : pageParam.getPageSize(),
                query == null ? null : query.getTitle(),
                query == null ? null : query.getStatus(),
                query == null ? null : query.getPriority(),
                null,
                true,
                null,
                null);
    }
}
