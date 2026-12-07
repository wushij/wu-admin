package com.admin.server.business.workorder.application.dto.view;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审批流转记录读模型。
 */
@Data
public class ApprovalRecordView {

    private Long id;
    private Long formId;
    private Long operatorUserId;
    private String operatorName;
    private String action;
    private String remark;
    private LocalDateTime createTime;
}
