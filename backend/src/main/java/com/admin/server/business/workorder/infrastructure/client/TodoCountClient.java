package com.admin.server.business.workorder.infrastructure.client;

import com.admin.server.business.workorder.api.WorkorderFacade;
import com.admin.server.platform.assistant.api.TodoCountPort;
import org.springframework.stereotype.Component;

/**
 * 待办统计契约实现：把 workorder 的统计能力适配为 assistant 侧端口。
 */
@Component
public class TodoCountClient implements TodoCountPort {

    private final WorkorderFacade workorderFacade;

    public TodoCountClient(WorkorderFacade workorderFacade) {
        this.workorderFacade = workorderFacade;
    }

    @Override
    public long countAssignedOpenTickets(Long userId) {
        return workorderFacade.countAssignedOpenTickets(userId);
    }

    @Override
    public long countPendingApproval(Long userId) {
        return workorderFacade.countPendingApproval(userId);
    }
}
