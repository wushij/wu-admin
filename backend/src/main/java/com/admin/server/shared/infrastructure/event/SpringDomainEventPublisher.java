package com.admin.server.shared.infrastructure.event;

import com.admin.server.shared.domain.event.DomainEvent;
import com.admin.server.shared.domain.event.DomainEventPublisher;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

/**
 * 基于 Spring 事件的领域事件发布器。
 *
 * <p><b>After-Commit 保证：</b>若当前存在活动事务，则注册事务同步回调，
 * 在 {@code afterCommit} 阶段才真正投递；事务回滚时事件被丢弃。</p>
 *
 * <p><b>监听方写法：</b>由于本类已经保证「提交后才投递」，监听方使用普通
 * {@code @EventListener} 即可，不需要再叠加 {@code @TransactionalEventListener}，
 * 否则会出现「事务已提交、监听器判定无活动事务而不执行」的问题。</p>
 */
@Component
public class SpringDomainEventPublisher implements DomainEventPublisher {

    private final ApplicationEventPublisher delegate;

    public SpringDomainEventPublisher(ApplicationEventPublisher delegate) {
        this.delegate = delegate;
    }

    @Override
    public void publish(DomainEvent event) {
        if (event != null) {
            publish(List.of(event));
        }
    }

    @Override
    public void publish(List<? extends DomainEvent> events) {
        if (events == null || events.isEmpty()) {
            return;
        }
        List<? extends DomainEvent> snapshot = List.copyOf(events);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    snapshot.forEach(delegate::publishEvent);
                }
            });
            return;
        }
        snapshot.forEach(delegate::publishEvent);
    }
}
