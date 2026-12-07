package com.admin.server.business.workorder.domain.repository;

import com.admin.server.business.workorder.domain.model.ApprovalForm;

import java.util.Optional;

/**
 * 审批单仓储接口。
 */
public interface ApprovalFormRepository {

    Optional<ApprovalForm> findById(Long id);

    /** 查询回收站中的记录（绕过 @TableLogic） */
    Optional<ApprovalForm> findDeletedById(Long id);

    ApprovalForm save(ApprovalForm form);

    /** 该用户是否已有待审批的注册审核单（注册流程幂等保护） */
    boolean existsSubmittedRegister(Long applicantUserId);

    void remove(Long id);

    void restore(Long id);

    void purge(Long id);
}
