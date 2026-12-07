package com.admin.server.business.workorder.infrastructure.persistence.converter;

import com.admin.server.business.workorder.domain.model.ApprovalForm;
import com.admin.server.business.workorder.domain.model.ApprovalNo;
import com.admin.server.business.workorder.domain.model.ApprovalRecord;
import com.admin.server.business.workorder.domain.model.ApprovalStatus;
import com.admin.server.business.workorder.infrastructure.persistence.po.ApprovalFormPO;
import com.admin.server.business.workorder.infrastructure.persistence.po.ApprovalRecordPO;
import org.springframework.stereotype.Component;

/**
 * 审批单 PO ↔ Domain 双向转换。
 */
@Component
public class ApprovalPersistenceConverter {

    public ApprovalFormPO toPO(ApprovalForm form) {
        ApprovalFormPO po = new ApprovalFormPO();
        po.setId(form.getId());
        po.setFormNo(form.getFormNo().value());
        po.setFormType(form.getFormType());
        po.setTitle(form.getTitle());
        po.setContent(form.getContent());
        po.setStatus(form.getStatus().name());
        po.setApplicantUserId(form.getApplicantUserId());
        po.setApproverUserId(form.getApproverUserId());
        po.setResultRemark(form.getResultRemark());
        po.setCreateTime(form.getCreateTime());
        po.setUpdateTime(form.getUpdateTime());
        return po;
    }

    public ApprovalForm toDomain(ApprovalFormPO po) {
        return ApprovalForm.restore(
                po.getId(),
                ApprovalNo.of(po.getFormNo()),
                po.getFormType(),
                po.getTitle(),
                po.getContent(),
                ApprovalStatus.parse(po.getStatus()),
                po.getApplicantUserId(),
                po.getApproverUserId(),
                po.getResultRemark(),
                po.getCreateTime(),
                po.getUpdateTime());
    }

    public ApprovalRecordPO toRecordPO(ApprovalRecord record) {
        ApprovalRecordPO po = new ApprovalRecordPO();
        po.setId(record.getId());
        po.setFormId(record.getFormId());
        po.setOperatorUserId(record.getOperatorUserId());
        po.setAction(record.getAction());
        po.setRemark(record.getRemark());
        po.setCreateTime(record.getCreateTime());
        return po;
    }

    public ApprovalRecord toRecordDomain(ApprovalRecordPO po) {
        return ApprovalRecord.restore(po.getId(), po.getFormId(), po.getOperatorUserId(),
                po.getAction(), po.getRemark(), po.getCreateTime());
    }
}
