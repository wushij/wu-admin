package com.admin.server.business.workorder.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审批流转记录响应视图。
 */
@Data
public class ApprovalRecordVO {

    private Long id;
    private Long formId;
    private Long operatorUserId;
    private String operatorName;
    private String action;
    private String remark;
    private LocalDateTime createTime;
}
