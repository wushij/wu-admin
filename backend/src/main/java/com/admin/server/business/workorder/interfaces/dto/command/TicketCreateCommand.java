package com.admin.server.business.workorder.interfaces.dto.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 创建工单请求。
 */
@Data
public class TicketCreateCommand {

    @NotBlank(message = "工单标题不能为空")
    @Size(max = 100, message = "标题最多 100 个字符")
    private String title;

    private String description;

    private String priority;

    private Long assigneeUserId;

    private LocalDateTime deadline;
}
