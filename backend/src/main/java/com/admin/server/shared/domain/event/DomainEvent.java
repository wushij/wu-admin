package com.admin.server.shared.domain.event;

import java.time.LocalDateTime;

/**
 * 领域事件。
 *
 * <p>事件是「已经发生的事实」，命名用过去时。由聚合根在业务方法内登记，
 * 应用层在事务提交后统一发布。</p>
 */
public interface DomainEvent {

    /**
     * 事件发生时间。
     */
    LocalDateTime occurredAt();
}
