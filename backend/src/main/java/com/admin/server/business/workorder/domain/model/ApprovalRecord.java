package com.admin.server.business.workorder.domain.model;

import com.admin.server.shared.domain.exception.DomainException;

import java.time.LocalDateTime;

/**
 * 审批流转记录（聚合内实体）。
 *
 * <p>记录每一次提交、审批、归档动作，用于追溯。</p>
 */
public class ApprovalRecord {

    private Long id;
    private Long formId;
    private Long operatorUserId;
    private String action;
    private String remark;
    private LocalDateTime createTime;

    private ApprovalRecord() {
    }

    public static ApprovalRecord create(Long formId, Long operatorUserId, String action, String remark) {
        if (formId == null || formId <= 0) {
            throw new DomainException(400, "审批单ID不能为空");
        }
        if (action == null || action.isBlank()) {
            throw new DomainException(400, "审批动作不能为空");
        }
        ApprovalRecord record = new ApprovalRecord();
        record.formId = formId;
        record.operatorUserId = operatorUserId;
        record.action = action;
        record.remark = remark;
        return record;
    }

    public static ApprovalRecord restore(Long id, Long formId, Long operatorUserId, String action,
                                         String remark, LocalDateTime createTime) {
        ApprovalRecord record = new ApprovalRecord();
        record.id = id;
        record.formId = formId;
        record.operatorUserId = operatorUserId;
        record.action = action;
        record.remark = remark;
        record.createTime = createTime;
        return record;
    }

    public void markPersisted(Long persistedId) {
        this.id = persistedId;
    }

    public Long getId() {
        return id;
    }

    public Long getFormId() {
        return formId;
    }

    public Long getOperatorUserId() {
        return operatorUserId;
    }

    public String getAction() {
        return action;
    }

    public String getRemark() {
        return remark;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }
}
