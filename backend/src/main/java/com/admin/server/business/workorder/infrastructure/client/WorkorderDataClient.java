package com.admin.server.business.workorder.infrastructure.client;

import com.admin.server.business.workorder.api.WorkorderFacade;
import com.admin.server.platform.support.api.WorkorderDataPort;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 工单数据契约实现：把 workorder 的导出/清理能力适配为 support 侧端口。
 */
@Component
public class WorkorderDataClient implements WorkorderDataPort {

    private final WorkorderFacade workorderFacade;

    public WorkorderDataClient(WorkorderFacade workorderFacade) {
        this.workorderFacade = workorderFacade;
    }

    @Override
    public List<TicketRow> exportTickets(int pageNo, int pageSize, String title, String status,
                                         String priority, Long assigneeUserId, Long currentUserId) {
        return workorderFacade.exportTickets(pageNo, pageSize, title, status, priority, assigneeUserId, currentUserId)
                .stream()
                .map(r -> new TicketRow(r.ticketNo(), r.title(), r.status(), r.priority(),
                        r.creatorName(), r.assigneeName(), r.deadline(), r.createTime()))
                .toList();
    }

    @Override
    public List<ApprovalRow> exportApprovals(int pageNo, int pageSize, String title,
                                             String formType, String status, Long currentUserId) {
        return workorderFacade.exportApprovals(pageNo, pageSize, title, formType, status, currentUserId)
                .stream()
                .map(r -> new ApprovalRow(r.formNo(), r.title(), r.formType(), r.status(),
                        r.applicantName(), r.approverName(), r.createTime(), r.updateTime()))
                .toList();
    }

    @Override
    public int purgeExpiredRecycleBin(LocalDateTime cutoff) {
        return workorderFacade.purgeExpiredRecycleBin(cutoff);
    }
}
