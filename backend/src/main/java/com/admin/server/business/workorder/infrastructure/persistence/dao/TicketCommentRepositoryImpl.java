package com.admin.server.business.workorder.infrastructure.persistence.dao;

import com.admin.server.business.workorder.domain.model.TicketComment;
import com.admin.server.business.workorder.domain.repository.TicketCommentRepository;
import com.admin.server.business.workorder.infrastructure.persistence.converter.TicketPersistenceConverter;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.TicketCommentMapper;
import com.admin.server.business.workorder.infrastructure.persistence.po.TicketCommentPO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * 工单评论仓储实现。
 */
@Repository
public class TicketCommentRepositoryImpl implements TicketCommentRepository {

    private final TicketCommentMapper ticketCommentMapper;
    private final TicketPersistenceConverter converter;

    public TicketCommentRepositoryImpl(TicketCommentMapper ticketCommentMapper,
                                        TicketPersistenceConverter converter) {
        this.ticketCommentMapper = ticketCommentMapper;
        this.converter = converter;
    }

    @Override
    public List<TicketComment> listByTicketId(Long ticketId) {
        List<TicketCommentPO> list = ticketCommentMapper.selectList(
                new LambdaQueryWrapper<TicketCommentPO>()
                        .eq(TicketCommentPO::getTicketId, ticketId)
                        .orderByAsc(TicketCommentPO::getCreateTime));
        return list.stream().map(converter::toCommentDomain).toList();
    }

    @Override
    public TicketComment save(TicketComment comment) {
        TicketCommentPO po = converter.toCommentPO(comment);
        ticketCommentMapper.insert(po);
        comment.markPersisted(po.getId());
        return comment;
    }

    @Override
    public void removeByTicketId(Long ticketId) {
        ticketCommentMapper.delete(new LambdaQueryWrapper<TicketCommentPO>()
                .eq(TicketCommentPO::getTicketId, ticketId));
    }

    @Override
    public void restoreByTicketId(Long ticketId) {
        ticketCommentMapper.restoreByTicketId(ticketId);
    }

    @Override
    public void purgeByTicketId(Long ticketId) {
        ticketCommentMapper.deletePhysicalByTicketId(ticketId);
    }
}
