package com.admin.server.business.workorder.application.command;

import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.visibility.ApprovalVisibilityRules;
import com.admin.server.business.workorder.domain.event.ApprovalDeletedEvent;
import com.admin.server.business.workorder.domain.model.ApprovalForm;
import com.admin.server.business.workorder.domain.repository.ApprovalFormRepository;
import com.admin.server.business.workorder.domain.repository.ApprovalRecordRepository;
import com.admin.server.shared.domain.event.DomainEventPublisher;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 审批单删除 / 恢复 / 彻底删除用例。
 */
@Service
public class ApprovalDeleteAppService {

    private final ApprovalFormRepository formRepository;
    private final ApprovalRecordRepository recordRepository;
    private final ApprovalVisibilityRules visibilityRules;
    private final DataScopePort dataScopePort;
    private final DomainEventPublisher eventPublisher;

    public ApprovalDeleteAppService(ApprovalFormRepository formRepository,
                                    ApprovalRecordRepository recordRepository,
                                    ApprovalVisibilityRules visibilityRules,
                                    DataScopePort dataScopePort,
                                    DomainEventPublisher eventPublisher) {
        this.formRepository = formRepository;
        this.recordRepository = recordRepository;
        this.visibilityRules = visibilityRules;
        this.dataScopePort = dataScopePort;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, Actor actor) {
        ApprovalForm form = load(id);
        assertVisible(form, actor);
        recordRepository.removeByFormId(id);
        formRepository.remove(id);
        form.markDeleted(false, actor.userId());
        eventPublisher.publish(form.pullDomainEvents());
    }

    @Transactional(rollbackFor = Exception.class)
    public void restore(Long id, Actor actor) {
        ApprovalForm form = formRepository.findDeletedById(id)
                .orElseThrow(() -> new DomainException(404, "回收站审批单不存在"));
        assertVisible(form, actor);
        formRepository.restore(id);
        recordRepository.restoreByFormId(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deletePermanent(Long id, Actor actor) {
        ApprovalForm form = formRepository.findDeletedById(id)
                .orElseThrow(() -> new DomainException(404, "回收站审批单不存在"));
        assertVisible(form, actor);
        recordRepository.purgeByFormId(id);
        formRepository.purge(id);
        eventPublisher.publish(new ApprovalDeletedEvent(id, true, actor.userId(), LocalDateTime.now()));
    }

    private ApprovalForm load(Long id) {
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
