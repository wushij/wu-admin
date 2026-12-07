package com.admin.server.business.workorder.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工单响应视图。
 *
 * <p>字段与旧接口完全一致，保证前端零改动。</p>
 */
@Data
public class TicketRespVO {

    private Long id;
    private String ticketNo;
    private String title;
    private String description;
    private String priority;
    private String status;
    private Long creatorUserId;
    private Long assigneeUserId;
    private String creatorName;
    private String assigneeName;
    private LocalDateTime deadline;
    private LocalDateTime closedTime;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
