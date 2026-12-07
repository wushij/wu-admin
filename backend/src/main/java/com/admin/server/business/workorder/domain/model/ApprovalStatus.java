package com.admin.server.business.workorder.domain.model;

import com.admin.server.business.workorder.domain.model.shared.DocumentStatus;
import com.admin.server.shared.domain.exception.DomainException;

/**
 * 审批单状态。
 */
public enum ApprovalStatus implements DocumentStatus {

    SUBMITTED("待审批", false),
    APPROVED("已通过", true),
    REJECTED("已驳回", true),
    ARCHIVED("已归档", true);

    private final String label;
    private final boolean terminal;

    ApprovalStatus(String label, boolean terminal) {
        this.label = label;
        this.terminal = terminal;
    }

    @Override
    public String label() {
        return label;
    }

    /**
     * 是否已结束审批（通过/驳回/归档）。
     */
    @Override
    public boolean isTerminal() {
        return terminal;
    }

    public static ApprovalStatus parse(String value) {
        if (value != null) {
            for (ApprovalStatus status : values()) {
                if (status.name().equals(value)) {
                    return status;
                }
            }
        }
        throw new DomainException(400, "审批状态不合法");
    }
}
