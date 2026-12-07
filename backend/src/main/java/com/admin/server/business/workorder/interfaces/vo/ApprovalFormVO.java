package com.admin.server.business.workorder.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审批单响应视图。
 */
@Data
public class ApprovalFormVO {

    private Long id;
    private String formNo;
    private String formType;
    private String title;
    private String content;
    private String status;
    private Long applicantUserId;
    private String applicantName;
    private Long approverUserId;
    private String approverName;
    private String resultRemark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
