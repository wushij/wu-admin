package com.admin.server.business.workorder.application.dto.view;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工单评论读模型。
 */
@Data
public class TicketCommentView {

    private Long id;
    private Long ticketId;
    private Long userId;
    private String username;
    private String content;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
