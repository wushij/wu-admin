package com.admin.server.business.workorder.application.dto.view;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审批单读模型。
 */
@Data
public class ApprovalFormView {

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
