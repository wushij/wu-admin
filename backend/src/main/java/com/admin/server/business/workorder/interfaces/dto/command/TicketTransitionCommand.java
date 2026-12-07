package com.admin.server.business.workorder.interfaces.dto.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 工单状态流转请求。
 */
@Data
public class TicketTransitionCommand {

    @NotNull(message = "工单ID不能为空")
    private Long id;

    @NotBlank(message = "目标状态不能为空")
    private String status;
}
