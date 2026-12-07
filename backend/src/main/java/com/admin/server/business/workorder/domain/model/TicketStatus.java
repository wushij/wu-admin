package com.admin.server.business.workorder.domain.model;

import com.admin.server.business.workorder.domain.model.shared.DocumentStatus;
import com.admin.server.shared.domain.exception.DomainException;

/**
 * 工单状态。
 *
 * <p>状态流转的合法性由 {@code TicketTransitionPolicy} 统一裁决，
 * 本枚举只描述状态自身语义。</p>
 */
public enum TicketStatus implements DocumentStatus {

    OPEN("待处理", false),
    IN_PROGRESS("处理中", false),
    RESOLVED("已解决", false),
    CLOSED("已关闭", true);

    private final String label;
    private final boolean terminal;

    TicketStatus(String label, boolean terminal) {
        this.label = label;
        this.terminal = terminal;
    }

    @Override
    public String label() {
        return label;
    }

    @Override
    public boolean isTerminal() {
        return terminal;
    }

    /** 是否为「未完结工作」，用于待办计数 */
    public boolean isOpenWork() {
        return this == OPEN || this == IN_PROGRESS;
    }

    /**
     * 解析状态码，非法值抛 400。
     */
    public static TicketStatus parse(String value) {
        if (value != null) {
            for (TicketStatus status : values()) {
                if (status.name().equals(value)) {
                    return status;
                }
            }
        }
        throw new DomainException(400, "状态不合法");
    }
}
