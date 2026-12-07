package com.admin.server.shared.domain.event;

import java.util.List;

/**
 * 领域事件发布器。
 *
 * <p>实现方必须保证：事务内登记的事件在<b>事务提交之后</b>才真正投递，
 * 事务回滚则丢弃，避免「业务没成功但通知已发出」的永久不一致。</p>
 */
public interface DomainEventPublisher {

    void publish(DomainEvent event);

    void publish(List<? extends DomainEvent> events);
}
