package com.admin.server.business.workorder.domain.model;

import com.admin.server.business.workorder.domain.model.shared.DocumentNo;
import com.admin.server.shared.domain.model.ValueObject;

/**
 * 工单编号值对象：{@code TK} 前缀特化。
 */
public record TicketNo(DocumentNo delegate) implements ValueObject {

    public static final String PREFIX = "TK";

    public static TicketNo of(String value) {
        return new TicketNo(new DocumentNo(value, PREFIX));
    }

    public String value() {
        return delegate.value();
    }

    @Override
    public String toString() {
        return value();
    }
}
