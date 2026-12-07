package com.admin.server.business.workorder.domain.model;

import com.admin.server.business.workorder.domain.event.ApprovalArchivedEvent;
import com.admin.server.business.workorder.domain.event.ApprovalDecidedEvent;
import com.admin.server.business.workorder.domain.policy.ApprovalTransitionPolicy;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.AggregateRoot;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 审批单聚合根。
 *
 * <p><b>不变量：</b>
 * <ul>
 *   <li>审批人必填，且不能是申请人自己；</li>
 *   <li>只有 {@link ApprovalStatus#SUBMITTED} 可审批；</li>
 *   <li>只有 {@link ApprovalStatus#APPROVED} / {@link ApprovalStatus#REJECTED} 可归档；</li>
 *   <li>状态流转由 {@link ApprovalTransitionPolicy} 裁决。</li>
 * </ul>
 */
public class ApprovalForm extends AggregateRoot {

    private Long id;
    private ApprovalNo formNo;
    private String formType;
    private String title;
    private String content;
    private ApprovalStatus status;
    /** 持久化时的原状态，用于仓储层执行状态条件更新以防止并发覆盖写 */
    private ApprovalStatus persistedStatus;
    private Long applicantUserId;
    private Long approverUserId;
    private String resultRemark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    private ApprovalForm() {
    }

    public static ApprovalForm create(ApprovalNo formNo, String formType, String title, String content,
                                      Long applicantUserId, Long approverUserId) {
        if (approverUserId == null || approverUserId <= 0) {
            throw new DomainException(400, "请选择审批人");
        }
        if (applicantUserId != null && applicantUserId > 0 && approverUserId.equals(applicantUserId)) {
            throw new DomainException(400, "不能选择自己作为审批人");
        }
        if (title == null || title.isBlank()) {
            throw new DomainException(400, "审批标题不能为空");
        }
        ApprovalForm form = new ApprovalForm();
        form.formNo = Objects.requireNonNull(formNo, "审批单编号不能为空");
        form.formType = formType == null || formType.isBlank() ? "GENERAL" : formType;
        form.title = title.trim();
        form.content = content;
        form.status = ApprovalStatus.SUBMITTED;
        form.applicantUserId = applicantUserId;
        form.approverUserId = approverUserId;
        return form;
    }

    public static ApprovalForm restore(Long id, ApprovalNo formNo, String formType, String title,
                                       String content, ApprovalStatus status, Long applicantUserId,
                                       Long approverUserId, String resultRemark,
                                       LocalDateTime createTime, LocalDateTime updateTime) {
        ApprovalForm form = new ApprovalForm();
        form.id = id;
        form.formNo = formNo;
        form.formType = formType;
        form.title = title;
        form.content = content;
        form.status = status;
        form.persistedStatus = status;
        form.applicantUserId = applicantUserId;
        form.approverUserId = approverUserId;
        form.resultRemark = resultRemark;
        form.createTime = createTime;
        form.updateTime = updateTime;
        return form;
    }

    /**
     * 审批决策。
     *
     * @param approved {@code true} 通过，{@code false} 驳回
     */
    public void decide(boolean approved, Long operatorUserId, String remark) {
        ApprovalStatus target = approved ? ApprovalStatus.APPROVED : ApprovalStatus.REJECTED;
        ApprovalTransitionPolicy.INSTANCE.assertCanTransit(status, target);
        this.status = target;
        this.resultRemark = remark;
        registerEvent(new ApprovalDecidedEvent(
                id,
                formNo.value(),
                formType,
                approved ? "APPROVE" : "REJECT",
                applicantUserId,
                operatorUserId,
                LocalDateTime.now()));
    }

    /**
     * 归档。归档不覆盖审批结论备注。
     */
    public void archive(Long operatorUserId) {
        ApprovalTransitionPolicy.INSTANCE.assertCanTransit(status, ApprovalStatus.ARCHIVED);
        this.status = ApprovalStatus.ARCHIVED;
        registerEvent(new ApprovalArchivedEvent(id, formNo.value(), operatorUserId, LocalDateTime.now()));
    }

    public void markDeleted(boolean permanent, Long operatorUserId) {
        registerEvent(new com.admin.server.business.workorder.domain.event.ApprovalDeletedEvent(
                id, permanent, operatorUserId, LocalDateTime.now()));
    }

    public void markPersisted(Long persistedId) {
        this.id = persistedId;
        this.persistedStatus = this.status;
    }

    /** 持久化更新成功后同步记录已落库状态 */
    public void refreshPersistedStatus() {
        this.persistedStatus = this.status;
    }

    public ApprovalStatus getPersistedStatus() {
        return persistedStatus;
    }

    // ---- 只读访问器 ----

    public Long getId() {
        return id;
    }

    public ApprovalNo getFormNo() {
        return formNo;
    }

    public String getFormType() {
        return formType;
    }

    public String getTitle() {
        return title;
    }

    public String getContent() {
        return content;
    }

    public ApprovalStatus getStatus() {
        return status;
    }

    public Long getApplicantUserId() {
        return applicantUserId;
    }

    public Long getApproverUserId() {
        return approverUserId;
    }

    public String getResultRemark() {
        return resultRemark;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public LocalDateTime getUpdateTime() {
        return updateTime;
    }
}
