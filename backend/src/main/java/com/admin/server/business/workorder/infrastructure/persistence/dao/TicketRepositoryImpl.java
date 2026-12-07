package com.admin.server.business.workorder.infrastructure.persistence.dao;

import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketId;
import com.admin.server.business.workorder.domain.repository.TicketRepository;
import com.admin.server.business.workorder.infrastructure.persistence.converter.TicketPersistenceConverter;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.TicketMapper;
import com.admin.server.business.workorder.infrastructure.persistence.po.TicketPO;
import com.admin.server.shared.domain.exception.DomainException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * 工单仓储实现。
 *
 * <p><b>乐观锁必须显式判空：</b>MyBatis-Plus 的 {@code OptimisticLockerInnerInterceptor}
 * 在版本冲突时只让 {@code updateById} 返回 0，<b>不会自动抛异常</b>。
 * 若不在这里拦截，并发覆盖写会静默丢失，前端还收到「成功」。</p>
 */
@Repository
public class TicketRepositoryImpl implements TicketRepository {

    private final TicketMapper ticketMapper;
    private final TicketPersistenceConverter converter;

    public TicketRepositoryImpl(TicketMapper ticketMapper, TicketPersistenceConverter converter) {
        this.ticketMapper = ticketMapper;
        this.converter = converter;
    }

    @Override
    public Optional<Ticket> findById(TicketId id) {
        TicketPO po = ticketMapper.selectById(id.value());
        return po == null ? Optional.empty() : Optional.of(converter.toDomain(po));
    }

    @Override
    public Optional<Ticket> findDeletedById(TicketId id) {
        TicketPO po = ticketMapper.selectDeletedById(id.value());
        return po == null ? Optional.empty() : Optional.of(converter.toDomain(po));
    }

    @Override
    public Ticket save(Ticket ticket) {
        TicketPO po = converter.toPO(ticket);
        if (ticket.getId() == null) {
            po.setVersion(0);
            ticketMapper.insert(po);
            ticket.markPersisted(po.getId(), po.getVersion() == null ? 0L : po.getVersion());
            return ticket;
        }
        int rows = ticketMapper.updateById(po);
        if (rows == 0) {
            if (ticketMapper.selectById(po.getId()) == null) {
                throw new DomainException(404, "工单不存在或已被删除");
            }
            throw new DomainException(409, "工单已被他人修改，请刷新后重试");
        }
        ticket.refreshVersion(po.getVersion() == null ? ticket.getVersion() + 1 : po.getVersion());
        return ticket;
    }

    @Override
    public void remove(TicketId id) {
        ticketMapper.deleteById(id.value());
    }

    @Override
    public void restore(TicketId id) {
        int rows = ticketMapper.restoreById(id.value());
        if (rows == 0) {
            throw new DomainException(404, "回收站工单不存在");
        }
    }

    @Override
    public void purge(TicketId id) {
        int rows = ticketMapper.deletePhysicalById(id.value());
        if (rows == 0) {
            throw new DomainException(404, "回收站工单不存在");
        }
    }

    @Override
    public long countOpenWork(Long assigneeUserId) {
        if (assigneeUserId == null || assigneeUserId <= 0) {
            return 0L;
        }
        Long count = ticketMapper.selectCount(new LambdaQueryWrapper<TicketPO>()
                .eq(TicketPO::getAssigneeUserId, assigneeUserId)
                .in(TicketPO::getStatus, List.of("OPEN", "IN_PROGRESS")));
        return count == null ? 0L : count;
    }

    @Override
    public List<Long> findExpiredRecycleIds(java.time.LocalDateTime cutoff, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 1000));
        return ticketMapper.selectExpiredRecycleIds(cutoff, safeLimit);
    }
}
