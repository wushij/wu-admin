package com.admin.server.business.workorder.domain.model;

import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.ValueObject;

/**
 * 工单标识值对象。
 *
 * <p>强类型包裹主键，防止与其他 {@code Long} id 错传。</p>
 */
public record TicketId(Long value) implements ValueObject {

    public TicketId {
        if (value == null || value <= 0) {
            throw new DomainException(400, "工单ID不合法");
        }
    }

    public static TicketId of(Long value) {
        return new TicketId(value);
    }

    public boolean isPersisted() {
        return value != null && value > 0;
    }
}
