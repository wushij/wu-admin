package com.admin.server.business.workorder.domain.repository;

import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketId;

import java.util.Optional;

/**
 * 工单聚合仓储接口。
 *
 * <p>实现位于 {@code infrastructure/persistence/dao}，领域层只声明能力。</p>
 */
public interface TicketRepository {

    Optional<Ticket> findById(TicketId id);

    /**
     * 查询回收站中的工单（deleted=1），供恢复/彻底删除前做可见性校验。
     */
    Optional<Ticket> findDeletedById(TicketId id);

    /**
     * 新建或更新聚合，返回带主键的聚合。
     *
     * <p>版本冲突时由实现层显式抛出异常（MyBatis-Plus 乐观锁在冲突时只返回 0 行，不会自动抛异常）。</p>
     */
    Ticket save(Ticket ticket);

    /** 逻辑删除（进入回收站） */
    void remove(TicketId id);

    /** 从回收站恢复 */
    void restore(TicketId id);

    /** 彻底删除 */
    void purge(TicketId id);

    /** 统计指派给指定用户的未完结工单数 */
    long countOpenWork(Long assigneeUserId);

    /** 查询回收站中超过保留期的工单 ID（供定时清理任务使用） */
    java.util.List<Long> findExpiredRecycleIds(java.time.LocalDateTime cutoff, int limit);
}
