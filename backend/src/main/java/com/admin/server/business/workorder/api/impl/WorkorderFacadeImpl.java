package com.admin.server.business.workorder.api.impl;

import com.admin.server.business.workorder.api.WorkorderFacade;
import com.admin.server.business.workorder.application.command.TicketDeleteAppService;
import com.admin.server.business.workorder.application.dto.TicketPageCriteria;
import com.admin.server.business.workorder.application.dto.view.ApprovalFormView;
import com.admin.server.business.workorder.application.dto.view.TicketView;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.application.query.ApprovalQueryService;
import com.admin.server.business.workorder.application.query.TicketQueryService;
import com.admin.server.business.workorder.domain.repository.TicketRepository;
import com.admin.server.shared.domain.model.Actor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 工单契约实现：把内部应用服务的能力收敛为纯数据接口，供平台底座调用。
 *
 * <p>位于 {@code api/impl}，只依赖应用层读模型与应用服务，不接触 interfaces 层的 VO。</p>
 */
@Service
public class WorkorderFacadeImpl implements WorkorderFacade {

    private final TicketRepository ticketRepository;
    private final TicketQueryService ticketQueryService;
    private final ApprovalQueryService approvalQueryService;
    private final TicketDeleteAppService ticketDeleteAppService;
    private final IdentityPort identityPort;

    public WorkorderFacadeImpl(TicketRepository ticketRepository,
                               TicketQueryService ticketQueryService,
                               ApprovalQueryService approvalQueryService,
                               TicketDeleteAppService ticketDeleteAppService,
                               IdentityPort identityPort) {
        this.ticketRepository = ticketRepository;
        this.ticketQueryService = ticketQueryService;
        this.approvalQueryService = approvalQueryService;
        this.ticketDeleteAppService = ticketDeleteAppService;
        this.identityPort = identityPort;
    }

    @Override
    public long countAssignedOpenTickets(Long userId) {
        if (userId == null || userId <= 0) {
            return 0L;
        }
        return ticketRepository.countOpenWork(userId);
    }

    @Override
    public long countPendingApproval(Long userId) {
        if (userId == null || userId <= 0) {
            return 0L;
        }
        return approvalQueryService.countPending(actor(userId));
    }

    @Override
    public int purgeExpiredRecycleBin(LocalDateTime cutoff) {
        return ticketDeleteAppService.purgeExpiredRecycleBin(cutoff);
    }

    @Override
    public List<TicketExportRow> exportTickets(int pageNo, int pageSize, String title, String status,
                                               String priority, Long assigneeUserId, Long currentUserId) {
        TicketPageCriteria criteria = new TicketPageCriteria(
                pageNo, pageSize, title, status, priority, assigneeUserId, false, null, null);
        return ticketQueryService.page(criteria, actor(currentUserId)).getList().stream()
                .map(this::toTicketRow)
                .toList();
    }

    @Override
    public List<ApprovalExportRow> exportApprovals(int pageNo, int pageSize, String title,
                                                   String formType, String status, Long currentUserId) {
        return approvalQueryService.exportPage(pageNo, pageSize, title, formType, status, actor(currentUserId))
                .getList().stream()
                .map(this::toApprovalRow)
                .toList();
    }

    /**
     * 导出场景只需要「用户身份 + 是否超管」，不构造完整登录态。
     */
    private Actor actor(Long userId) {
        if (userId == null || userId <= 0) {
            return null;
        }
        return new Actor(userId, null, null, identityPort.hasRole(userId, "super_admin"));
    }

    private TicketExportRow toTicketRow(TicketView view) {
        return new TicketExportRow(
                view.getTicketNo(), view.getTitle(), view.getStatus(), view.getPriority(),
                view.getCreatorName(), view.getAssigneeName(), view.getDeadline(), view.getCreateTime());
    }

    private ApprovalExportRow toApprovalRow(ApprovalFormView view) {
        return new ApprovalExportRow(
                view.getFormNo(), view.getTitle(), view.getFormType(), view.getStatus(),
                view.getApplicantName(), view.getApproverName(), view.getCreateTime(), view.getUpdateTime());
    }
}
