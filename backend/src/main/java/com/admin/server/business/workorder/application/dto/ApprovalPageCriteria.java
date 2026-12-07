package com.admin.server.business.workorder.application.dto;

/**
 * 审批单分页查询条件。
 */
public record ApprovalPageCriteria(
        int pageNo,
        int pageSize,
        String title,
        String formType,
        String status) {
}
