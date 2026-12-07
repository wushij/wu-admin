package com.admin.server.business.workorder.domain.repository;

import com.admin.server.business.workorder.domain.model.ApprovalRecord;

import java.util.List;

/**
 * 审批流转记录仓储接口。
 */
public interface ApprovalRecordRepository {

    List<ApprovalRecord> listByFormId(Long formId);

    ApprovalRecord save(ApprovalRecord record);

    void removeByFormId(Long formId);

    void restoreByFormId(Long formId);

    void purgeByFormId(Long formId);
}
