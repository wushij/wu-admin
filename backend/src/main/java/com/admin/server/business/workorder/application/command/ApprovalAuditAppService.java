package com.admin.server.business.workorder.application.command;

import cn.hutool.json.JSONUtil;
import com.admin.server.business.workorder.application.port.ApprovalConfigPort;
import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.application.port.NotificationPort;
import com.admin.server.business.workorder.application.visibility.ApprovalVisibilityRules;
import com.admin.server.business.workorder.domain.model.ApprovalForm;
import com.admin.server.business.workorder.domain.model.ApprovalRecord;
import com.admin.server.business.workorder.domain.repository.ApprovalFormRepository;
import com.admin.server.business.workorder.domain.repository.ApprovalRecordRepository;
import com.admin.server.framework.log.core.OperLogContext;
import com.admin.server.platform.iam.api.RegisterApprovalDecidedEvent;
import com.admin.server.shared.domain.event.DomainEventPublisher;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 审批决策与归档用例。
 */
@Service
public class ApprovalAuditAppService {

    private static final String PERMISSION_APPROVE = "system:approval:approve";
    private static final String PERMISSION_ARCHIVE = "system:approval:archive";
    private static final String BIZ_TYPE_APPROVAL = "APPROVAL";

    private final ApprovalFormRepository formRepository;
    private final ApprovalRecordRepository recordRepository;
    private final IdentityPort identityPort;
    private final NotificationPort notificationPort;
    private final ApprovalConfigPort approvalConfigPort;
    private final ApprovalVisibilityRules visibilityRules;
    private final DataScopePort dataScopePort;
    private final DomainEventPublisher eventPublisher;

    public ApprovalAuditAppService(ApprovalFormRepository formRepository,
                                   ApprovalRecordRepository recordRepository,
                                   IdentityPort identityPort,
                                   NotificationPort notificationPort,
                                   ApprovalConfigPort approvalConfigPort,
                                   ApprovalVisibilityRules visibilityRules,
                                   DataScopePort dataScopePort,
                                   DomainEventPublisher eventPublisher) {
        this.formRepository = formRepository;
        this.recordRepository = recordRepository;
        this.identityPort = identityPort;
        this.notificationPort = notificationPort;
        this.approvalConfigPort = approvalConfigPort;
        this.visibilityRules = visibilityRules;
        this.dataScopePort = dataScopePort;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(rollbackFor = Exception.class)
    public void decide(Long formId, boolean approved, String remark, Actor actor) {
        ApprovalForm form = load(formId);
        assertVisible(form, actor);
        assertCanDecide(form, actor);

        // 写入中文操作摘要，避免前端把请求体里的 APPROVE/REJECT 枚举当成摘要展示
        OperLogContext.setAction((approved ? "审批通过" : "审批驳回") + "「" + displayTitle(form, formId) + "」");

        form.decide(approved, actor.userId(), remark);
        formRepository.save(form);
        recordRepository.save(ApprovalRecord.create(
                formId, actor.userId(), approved ? "APPROVE" : "REJECT", remark));

        eventPublisher.publish(form.pullDomainEvents());
        notificationPort.markRead(actor.userId(), BIZ_TYPE_APPROVAL, formId);
        publishRegisterDecidedIfNeeded(form, approved);
    }

    /**
     * 注册审核单决策后发布身份上下文的集成事件，由 iam 回写用户状态。
     *
     * <p>事件契约定义在 {@code platform/iam/api}，本模块作为审批执行方发布；
     * 依赖方向为 {@code business → platform/*.api}，工单上下文不需要认识 iam 的实现。</p>
     */
    private void publishRegisterDecidedIfNeeded(ApprovalForm form, boolean approved) {
        if (!visibilityRules.isRegisterForm(form)) {
            return;
        }
        Long registerUserId = parseRegisterUserId(form.getContent());
        if (registerUserId != null && registerUserId > 0) {
            eventPublisher.publish(new RegisterApprovalDecidedEvent(
                    registerUserId, approved, form.getId(), LocalDateTime.now()));
        }
    }

    private Long parseRegisterUserId(String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        try {
            return JSONUtil.parseObj(content).getLong("userId");
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void archive(Long formId, String remark, Actor actor) {
        ApprovalForm form = load(formId);
        assertVisible(form, actor);
        assertCanArchive(form, actor);

        OperLogContext.setAction("归档审批单「" + displayTitle(form, formId) + "」");

        form.archive(actor.userId());
        formRepository.save(form);
        recordRepository.save(ApprovalRecord.create(formId, actor.userId(), "ARCHIVE", remark));
        eventPublisher.publish(form.pullDomainEvents());
    }

    /** 操作摘要里展示的审批单标题；历史数据标题为空时返回空串，不展示无业务含义的主键 */
    private String displayTitle(ApprovalForm form, Long formId) {
        String title = form.getTitle();
        return title == null || title.isBlank() ? "" : title;
    }

    /**
     * 审批权：超管 / 注册单且有审批权限或配置为审核人 / 指定审批人。
     */
    private void assertCanDecide(ApprovalForm form, Actor actor) {
        if (actor.superAdmin()) {
            return;
        }
        if (visibilityRules.isRegisterForm(form)) {
            boolean configuredAuditor = approvalConfigPort.registerAuditorUserIds().contains(actor.userId());
            if (configuredAuditor || identityPort.hasPermission(actor.userId(), PERMISSION_APPROVE)) {
                return;
            }
        }
        if (actor.is(form.getApproverUserId())) {
            return;
        }
        throw new DomainException(403, "仅审批人可操作");
    }

    /**
     * 归档权：超管 / 注册单且有归档权限 / 申请人本人。
     */
    private void assertCanArchive(ApprovalForm form, Actor actor) {
        if (actor.superAdmin()) {
            return;
        }
        if (visibilityRules.isRegisterForm(form)
                && identityPort.hasPermission(actor.userId(), PERMISSION_ARCHIVE)) {
            return;
        }
        if (actor.is(form.getApplicantUserId())) {
            return;
        }
        throw new DomainException(403, "仅申请人可归档");
    }

    private ApprovalForm load(Long formId) {
        return formRepository.findById(formId)
                .orElseThrow(() -> new DomainException(404, "审批单不存在"));
    }

    private void assertVisible(ApprovalForm form, Actor actor) {
        DataScopePort.Scope scope = dataScopePort.currentScope(actor);
        if (!visibilityRules.canSee(form, actor, scope)) {
            throw new DomainException(403, "无权查看该审批单");
        }
    }
}
