package com.admin.server.business.workorder.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工单评论响应视图。
 */
@Data
public class TicketCommentVO {

    private Long id;
    private Long ticketId;
    private Long userId;
    private String username;
    private String content;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
