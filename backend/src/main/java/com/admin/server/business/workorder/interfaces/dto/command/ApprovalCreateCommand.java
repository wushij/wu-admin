package com.admin.server.business.workorder.interfaces.dto.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 提交审批单请求。
 */
@Data
public class ApprovalCreateCommand {

    private String formType;

    @NotBlank(message = "审批标题不能为空")
    private String title;

    private String content;

    @NotNull(message = "请选择审批人")
    private Long approverUserId;
}
