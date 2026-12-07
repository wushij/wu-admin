package com.admin.server.business.workorder.interfaces.dto.query;

import lombok.Data;

/**
 * 审批单分页查询请求。
 */
@Data
public class ApprovalPageQuery {

    private String title;

    private String formType;

    private String status;
}
