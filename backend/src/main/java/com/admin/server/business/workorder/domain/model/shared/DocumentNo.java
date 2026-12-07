package com.admin.server.business.workorder.domain.model.shared;

import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.ValueObject;

/**
 * 通用单据编号。
 *
 * <p>只承载「非空、长度、前缀」三条通用规则，具体前缀由子类型特化
 * （工单 {@code TK}、审批 {@code AP}）。</p>
 *
 * <p><b>不要直接把 TicketNo 改成 DocumentNo 到处用</b>：强类型标识的意义就是
 * 「工单编号不能误传给审批编号」，共享的是校验机制，不是类型本身。</p>
 */
public record DocumentNo(String value, String prefix) implements ValueObject {

    public DocumentNo {
        if (value == null || value.isBlank()) {
            throw new DomainException(400, "单据编号不能为空");
        }
        if (value.length() > 64) {
            throw new DomainException(400, "单据编号不能超过 64 位");
        }
        if (prefix == null || prefix.isBlank()) {
            throw new DomainException(400, "单据编号前缀不能为空");
        }
        if (!value.startsWith(prefix)) {
            throw new DomainException(400, "单据编号必须以 " + prefix + " 开头");
        }
    }
}
