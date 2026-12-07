package com.admin.server.business.workorder.interfaces.dto.command;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 新增工单评论请求。
 */
@Data
public class TicketCommentCreateCommand {

    @NotNull(message = "工单ID不能为空")
    private Long ticketId;

    @NotBlank(message = "评论内容不能为空")
    private String content;
}
