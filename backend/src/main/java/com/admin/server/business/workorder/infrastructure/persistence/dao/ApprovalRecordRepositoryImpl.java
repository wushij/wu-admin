package com.admin.server.business.workorder.infrastructure.persistence.dao;

import com.admin.server.business.workorder.domain.model.ApprovalRecord;
import com.admin.server.business.workorder.domain.repository.ApprovalRecordRepository;
import com.admin.server.business.workorder.infrastructure.persistence.converter.ApprovalPersistenceConverter;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.ApprovalRecordMapper;
import com.admin.server.business.workorder.infrastructure.persistence.po.ApprovalRecordPO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 审批流转记录仓储实现。
 */
@Repository
public class ApprovalRecordRepositoryImpl implements ApprovalRecordRepository {

    private final ApprovalRecordMapper approvalRecordMapper;
    private final ApprovalPersistenceConverter converter;

    public ApprovalRecordRepositoryImpl(ApprovalRecordMapper approvalRecordMapper,
                                        ApprovalPersistenceConverter converter) {
        this.approvalRecordMapper = approvalRecordMapper;
        this.converter = converter;
    }

    @Override
    public List<ApprovalRecord> listByFormId(Long formId) {
        List<ApprovalRecordPO> list = approvalRecordMapper.selectList(
                new LambdaQueryWrapper<ApprovalRecordPO>()
                        .eq(ApprovalRecordPO::getFormId, formId)
                        .orderByAsc(ApprovalRecordPO::getCreateTime));
        return list.stream().map(converter::toRecordDomain).toList();
    }

    @Override
    public ApprovalRecord save(ApprovalRecord record) {
        ApprovalRecordPO po = converter.toRecordPO(record);
        approvalRecordMapper.insert(po);
        record.markPersisted(po.getId());
        return record;
    }

    @Override
    public void removeByFormId(Long formId) {
        approvalRecordMapper.delete(new LambdaQueryWrapper<ApprovalRecordPO>()
                .eq(ApprovalRecordPO::getFormId, formId));
    }

    @Override
    public void restoreByFormId(Long formId) {
        approvalRecordMapper.restoreByFormId(formId);
    }

    @Override
    public void purgeByFormId(Long formId) {
        approvalRecordMapper.deletePhysicalByFormId(formId);
    }
}
