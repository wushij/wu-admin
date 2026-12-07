package com.admin.server.business.workorder.interfaces.vo;

import lombok.Data;

/**
 * 审批人选项。
 */
@Data
public class ApprovalApproverOptionVO {

    private Long id;
    private String username;
    private String nickname;
}
