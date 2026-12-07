package com.admin.server.business.workorder.application.dto;

/**
 * 提交审批单的应用层入参。
 */
public record ApprovalCreateData(
        String formType,
        String title,
        String content,
        Long approverUserId) {
}
