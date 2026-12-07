package com.admin.server.shared.domain.model;

import com.admin.server.shared.domain.event.DomainEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * 聚合根基类。
 *
 * <p>聚合根是业务不变量的守卫者：状态变更只能通过聚合方法完成，
 * 外部不能直接 set 字段。业务方法内通过 {@link #registerEvent} 登记领域事件，
 * 应用层持久化后调用 {@link #pullDomainEvents} 拉取并发布。</p>
 */
public abstract class AggregateRoot {

    private final List<DomainEvent> domainEvents = new ArrayList<>();

    /**
     * 登记领域事件。仅允许聚合内部调用。
     */
    protected void registerEvent(DomainEvent event) {
        if (event != null) {
            domainEvents.add(event);
        }
    }

    /**
     * 拉取并清空已登记的领域事件。
     *
     * <p>拉取即清空，防止同一事件被重复发布。</p>
     */
    public List<DomainEvent> pullDomainEvents() {
        List<DomainEvent> events = List.copyOf(domainEvents);
        domainEvents.clear();
        return events;
    }
}
