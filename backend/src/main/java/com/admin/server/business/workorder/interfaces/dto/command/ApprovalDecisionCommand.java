package com.admin.server.business.workorder.interfaces.dto.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 审批决策请求。
 */
@Data
public class ApprovalDecisionCommand {

    @NotNull(message = "审批单ID不能为空")
    private Long id;

    @NotBlank(message = "审批动作不能为空")
    private String action;

    private String remark;
}
