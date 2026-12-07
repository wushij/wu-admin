package com.admin.server.business.workorder.application.dto.view;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工单读模型。
 *
 * <p>位于应用层，供查询服务与内部契约使用；接口层再转换为 {@code TicketRespVO}，
 * 避免 application 反向依赖 interfaces。</p>
 */
@Data
public class TicketView {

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
