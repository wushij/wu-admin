package com.admin.server.business.workorder.domain.model;

import com.admin.server.business.workorder.domain.model.shared.DocumentNo;
import com.admin.server.shared.domain.model.ValueObject;

/**
 * 审批单编号值对象。
 *
 * <p>兼容两种前缀：普通审批单 {@code AP}，注册审核单 {@code RG}。</p>
 */
public record ApprovalNo(DocumentNo delegate) implements ValueObject {

    public static final String PREFIX_APPROVAL = "AP";
    public static final String PREFIX_REGISTER = "RG";

    public static ApprovalNo of(String value) {
        String prefix = value != null && value.startsWith(PREFIX_REGISTER)
                ? PREFIX_REGISTER
                : PREFIX_APPROVAL;
        return new ApprovalNo(new DocumentNo(value, prefix));
    }

    public String value() {
        return delegate.value();
    }

    @Override
    public String toString() {
        return value();
    }
}
