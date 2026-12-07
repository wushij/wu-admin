package com.admin.server.business.workorder.infrastructure.persistence.dao;

import com.admin.server.business.workorder.domain.model.ApprovalForm;
import com.admin.server.business.workorder.domain.repository.ApprovalFormRepository;
import com.admin.server.business.workorder.infrastructure.persistence.converter.ApprovalPersistenceConverter;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.ApprovalFormMapper;
import com.admin.server.business.workorder.infrastructure.persistence.po.ApprovalFormPO;
import com.admin.server.shared.domain.exception.DomainException;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 审批单仓储实现。
 */
@Repository
public class ApprovalFormRepositoryImpl implements ApprovalFormRepository {

    private final ApprovalFormMapper approvalFormMapper;
    private final ApprovalPersistenceConverter converter;

    public ApprovalFormRepositoryImpl(ApprovalFormMapper approvalFormMapper,
                                      ApprovalPersistenceConverter converter) {
        this.approvalFormMapper = approvalFormMapper;
        this.converter = converter;
    }

    @Override
    public Optional<ApprovalForm> findById(Long id) {
        ApprovalFormPO po = approvalFormMapper.selectById(id);
        return po == null ? Optional.empty() : Optional.of(converter.toDomain(po));
    }

    @Override
    public Optional<ApprovalForm> findDeletedById(Long id) {
        ApprovalFormPO po = approvalFormMapper.selectDeletedById(id);
        return po == null ? Optional.empty() : Optional.of(converter.toDomain(po));
    }

    @Override
    public ApprovalForm save(ApprovalForm form) {
        ApprovalFormPO po = converter.toPO(form);
        if (form.getId() == null) {
            approvalFormMapper.insert(po);
            form.markPersisted(po.getId());
            return form;
        }
        int rows;
        if (form.getPersistedStatus() != null) {
            ApprovalFormPO updatePo = new ApprovalFormPO();
            updatePo.setFormType(po.getFormType());
            updatePo.setTitle(po.getTitle());
            updatePo.setContent(po.getContent());
            updatePo.setStatus(po.getStatus());
            updatePo.setApproverUserId(po.getApproverUserId());
            updatePo.setResultRemark(po.getResultRemark());
            rows = approvalFormMapper.update(updatePo, new LambdaUpdateWrapper<ApprovalFormPO>()
                    .eq(ApprovalFormPO::getId, po.getId())
                    .eq(ApprovalFormPO::getStatus, form.getPersistedStatus().name()));
        } else {
            rows = approvalFormMapper.updateById(po);
        }
        if (rows == 0) {
            if (approvalFormMapper.selectById(po.getId()) == null) {
                throw new DomainException(404, "审批单不存在或已被删除");
            }
            throw new DomainException(409, "审批单已被他人修改，请刷新后重试");
        }
        form.refreshPersistedStatus();
        return form;
    }

    @Override
    public boolean existsSubmittedRegister(Long applicantUserId) {
        if (applicantUserId == null || applicantUserId <= 0) {
            return false;
        }
        Long count = approvalFormMapper.selectCount(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<ApprovalFormPO>()
                        .eq(ApprovalFormPO::getFormType, "REGISTER")
                        .eq(ApprovalFormPO::getApplicantUserId, applicantUserId)
                        .eq(ApprovalFormPO::getStatus, "SUBMITTED"));
        return count != null && count > 0;
    }

    @Override
    public void remove(Long id) {
        approvalFormMapper.deleteById(id);
    }

    @Override
    public void restore(Long id) {
        int rows = approvalFormMapper.restoreById(id);
        if (rows == 0) {
            throw new DomainException(404, "回收站审批单不存在");
        }
    }

    @Override
    public void purge(Long id) {
        int rows = approvalFormMapper.deletePhysicalById(id);
        if (rows == 0) {
            throw new DomainException(404, "回收站审批单不存在");
        }
    }
}
