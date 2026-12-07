package com.admin.server.business.workorder.infrastructure.persistence.dao;

import com.admin.server.business.workorder.domain.model.TicketAttachment;
import com.admin.server.business.workorder.domain.repository.TicketAttachmentRepository;
import com.admin.server.business.workorder.infrastructure.persistence.converter.TicketPersistenceConverter;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.TicketAttachmentMapper;
import com.admin.server.business.workorder.infrastructure.persistence.po.TicketAttachmentPO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 工单附件仓储实现。
 */
@Repository
public class TicketAttachmentRepositoryImpl implements TicketAttachmentRepository {

    private final TicketAttachmentMapper ticketAttachmentMapper;
    private final TicketPersistenceConverter converter;

    public TicketAttachmentRepositoryImpl(TicketAttachmentMapper ticketAttachmentMapper,
                                          TicketPersistenceConverter converter) {
        this.ticketAttachmentMapper = ticketAttachmentMapper;
        this.converter = converter;
    }

    @Override
    public Optional<TicketAttachment> findById(Long id) {
        TicketAttachmentPO po = ticketAttachmentMapper.selectById(id);
        return po == null ? Optional.empty() : Optional.of(converter.toAttachmentDomain(po));
    }

    @Override
    public List<TicketAttachment> listByTicketId(Long ticketId) {
        List<TicketAttachmentPO> list = ticketAttachmentMapper.selectList(
                new LambdaQueryWrapper<TicketAttachmentPO>()
                        .eq(TicketAttachmentPO::getTicketId, ticketId)
                        .orderByDesc(TicketAttachmentPO::getCreateTime));
        return list.stream().map(converter::toAttachmentDomain).toList();
    }

    @Override
    public List<TicketAttachment> listAllByTicketId(Long ticketId) {
        // 含已逻辑删除记录：彻底删除工单时附件已随删除流程置 deleted=1，
        // 普通查询会被 @TableLogic 过滤，导致物理文件无法清理
        List<TicketAttachmentPO> list = ticketAttachmentMapper.selectAllByTicketIdIncludeDeleted(ticketId);
        return list == null ? List.of() : list.stream().map(converter::toAttachmentDomain).toList();
    }

    @Override
    public TicketAttachment save(TicketAttachment attachment) {
        TicketAttachmentPO po = converter.toAttachmentPO(attachment);
        ticketAttachmentMapper.insert(po);
        attachment.markPersisted(po.getId());
        return attachment;
    }

    @Override
    public void removeByTicketId(Long ticketId) {
        ticketAttachmentMapper.delete(new LambdaQueryWrapper<TicketAttachmentPO>()
                .eq(TicketAttachmentPO::getTicketId, ticketId));
    }

    @Override
    public void restoreByTicketId(Long ticketId) {
        ticketAttachmentMapper.restoreByTicketId(ticketId);
    }

    @Override
    public void purgeByTicketId(Long ticketId) {
        ticketAttachmentMapper.deletePhysicalByTicketId(ticketId);
    }
}
