package com.admin.server.business.workorder.infrastructure.recycle;

import com.admin.server.business.workorder.infrastructure.persistence.mapper.ApprovalFormMapper;
import com.admin.server.shared.application.port.RecycleSummaryContributor;
import org.springframework.stereotype.Component;

/**
 * 审批单回收站统计贡献者。
 */
@Component
public class ApprovalRecycleContributor implements RecycleSummaryContributor {

    private final ApprovalFormMapper approvalFormMapper;

    public ApprovalRecycleContributor(ApprovalFormMapper approvalFormMapper) {
        this.approvalFormMapper = approvalFormMapper;
    }

    @Override
    public String bizType() {
        return BIZ_APPROVAL;
    }

    @Override
    public long countDeleted() {
        return approvalFormMapper.countDeleted();
    }
}
