package com.admin.server.business.workorder.interfaces.dto.command;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 审批单归档请求。
 */
@Data
public class ApprovalArchiveCommand {

    @NotNull(message = "审批单ID不能为空")
    private Long id;

    private String remark;
}
