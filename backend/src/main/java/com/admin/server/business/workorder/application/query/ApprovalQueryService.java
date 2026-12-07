package com.admin.server.business.workorder.application.query;

import com.admin.server.business.workorder.application.dto.ApprovalPageCriteria;
import com.admin.server.business.workorder.application.dto.view.ApprovalFormView;
import com.admin.server.business.workorder.application.dto.view.ApprovalRecordView;
import com.admin.server.business.workorder.application.dto.view.UserOptionView;
import com.admin.server.business.workorder.application.port.ApprovalReadPort;
import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.application.visibility.ApprovalVisibilityRules;
import com.admin.server.business.workorder.domain.model.ApprovalForm;
import com.admin.server.business.workorder.domain.repository.ApprovalFormRepository;
import com.admin.server.common.core.PageResult;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

/**
 * 审批单读用例。
 */
@Service
public class ApprovalQueryService {

    private final ApprovalFormRepository formRepository;
    private final ApprovalReadPort readPort;
    private final ApprovalVisibilityRules visibilityRules;
    private final DataScopePort dataScopePort;
    private final IdentityPort identityPort;

    public ApprovalQueryService(ApprovalFormRepository formRepository,
                                ApprovalReadPort readPort,
                                ApprovalVisibilityRules visibilityRules,
                                DataScopePort dataScopePort,
                                IdentityPort identityPort) {
        this.formRepository = formRepository;
        this.readPort = readPort;
        this.visibilityRules = visibilityRules;
        this.dataScopePort = dataScopePort;
        this.identityPort = identityPort;
    }

    public PageResult<ApprovalFormView> page(ApprovalPageCriteria criteria, Actor actor) {
        DataScopePort.Scope scope = dataScopePort.currentScope(actor);
        return readPort.page(criteria, actor, scope);
    }

    public PageResult<ApprovalFormView> recyclePage(ApprovalPageCriteria criteria, Actor actor) {
        DataScopePort.Scope scope = dataScopePort.currentScope(actor);
        return readPort.pageDeleted(criteria, actor, scope);
    }

    /**
     * 导出专用分页（沿用旧导出口径：有查询权限看全部，否则只看本人相关）。
     */
    public PageResult<ApprovalFormView> exportPage(int pageNo, int pageSize, String title,
                                                 String formType, String status, Actor actor) {
        boolean canQueryAll = actor != null && (actor.superAdmin()
                || identityPort.hasPermission(actor.userId(), "system:approval:query"));
        Long userId = actor == null ? null : actor.userId();
        return readPort.exportPage(pageNo, pageSize, title, formType, status, canQueryAll, userId);
    }

    public ApprovalFormView get(Long id, Actor actor) {
        assertVisible(load(id), actor);
        return readPort.findById(id);
    }

    public List<ApprovalRecordView> records(Long formId, Actor actor) {
        assertVisible(load(formId), actor);
        return readPort.listRecords(formId);
    }

    public List<UserOptionView> listApproverOptions(Actor actor) {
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

    public long countPending(Actor actor) {
        if (actor == null || actor.userId() == null || actor.userId() <= 0) {
            return 0L;
        }
        boolean canHandleRegister = visibilityRules.canHandleRegisterForm(actor.userId());
        return readPort.countPending(actor.userId(), canHandleRegister);
    }

    private ApprovalForm load(Long id) {
        if (id == null) {
            throw new DomainException(400, "审批单ID不能为空");
        }
        return formRepository.findById(id)
                .orElseThrow(() -> new DomainException(404, "审批单不存在"));
    }

    private void assertVisible(ApprovalForm form, Actor actor) {
        DataScopePort.Scope scope = dataScopePort.currentScope(actor);
        if (!visibilityRules.canSee(form, actor, scope)) {
            throw new DomainException(403, "无权查看该审批单");
        }
    }
}
