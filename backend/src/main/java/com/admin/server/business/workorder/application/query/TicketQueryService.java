package com.admin.server.business.workorder.application.query;

import com.admin.server.business.workorder.application.dto.TicketPageCriteria;
import com.admin.server.business.workorder.application.dto.view.TicketAttachmentView;
import com.admin.server.business.workorder.application.dto.view.TicketCommentView;
import com.admin.server.business.workorder.application.dto.view.TicketView;
import com.admin.server.business.workorder.application.dto.view.UserOptionView;
import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.application.port.TicketReadPort;
import com.admin.server.business.workorder.application.visibility.TicketVisibilityRules;
import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketId;
import com.admin.server.business.workorder.domain.repository.TicketRepository;
import com.admin.server.common.core.PageResult;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

/**
 * 工单读用例。
 *
 * <p>列表与详情走读模型（{@link TicketReadDao}），不加载完整聚合；
 * 详情仍需加载聚合做可见性校验，保证与列表口径一致。</p>
 */
@Service
public class TicketQueryService {

    private final TicketRepository ticketRepository;
    private final TicketReadPort readPort;
    private final TicketVisibilityRules visibilityRules;
    private final DataScopePort dataScopePort;
    private final IdentityPort identityPort;

    public TicketQueryService(TicketRepository ticketRepository,
                              TicketReadPort readPort,
                              TicketVisibilityRules visibilityRules,
                              DataScopePort dataScopePort,
                              IdentityPort identityPort) {
        this.ticketRepository = ticketRepository;
        this.readPort = readPort;
        this.visibilityRules = visibilityRules;
        this.dataScopePort = dataScopePort;
        this.identityPort = identityPort;
    }

    public PageResult<TicketView> page(TicketPageCriteria criteria, Actor actor) {
        DataScopePort.Scope scope = dataScopePort.currentScope(actor);
        return readPort.page(criteria, actor, scope);
    }

    public PageResult<TicketView> recyclePage(TicketPageCriteria criteria) {
        return readPort.pageDeleted(criteria);
    }

    public TicketView getDetail(Long id, Actor actor) {
        Ticket ticket = load(id);
        assertVisible(ticket, actor);
        return readPort.findById(id);
    }

    public List<TicketCommentView> listComments(Long ticketId, Actor actor) {
        assertVisible(load(ticketId), actor);
        return readPort.listComments(ticketId);
    }

    public List<TicketAttachmentView> listAttachments(Long ticketId, Actor actor) {
        assertVisible(load(ticketId), actor);
        return readPort.listAttachments(ticketId);
    }

    public List<UserOptionView> listAssigneeOptions(Actor actor) {
        return identityPort.listEnabledUsers().stream()
                .filter(u -> actor == null || !u.id().equals(actor.userId()))
                .sorted(Comparator.comparing(IdentityPort.UserInfo::username,
                        Comparator.nullsLast(String::compareTo)))
                .map(u -> {
                    UserOptionView vo = new UserOptionView();
                    vo.setId(u.id());
                    vo.setUsername(u.username());
                    vo.setNickname(u.nickname());
                    return vo;
                })
                .toList();
    }

    private Ticket load(Long id) {
        if (id == null) {
            throw new DomainException(400, "工单ID不能为空");
        }
        return ticketRepository.findById(TicketId.of(id))
                .orElseThrow(() -> new DomainException(404, "工单不存在"));
    }

    private void assertVisible(Ticket ticket, Actor actor) {
        DataScopePort.Scope scope = dataScopePort.currentScope(actor);
        if (!visibilityRules.canSee(ticket, actor, scope)) {
            throw new DomainException(403, "无权访问该工单");
        }
    }
}
