package com.admin.server.business.workorder.interfaces.dto.query;

import lombok.Data;

/**
 * 工单分页查询请求。
 */
@Data
public class TicketPageQuery {

    private String title;

    private String status;

    private String priority;

    private Long assigneeUserId;
}
