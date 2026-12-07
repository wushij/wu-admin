package com.admin.server.business.workorder.domain.service;

import com.admin.server.business.workorder.domain.model.ApprovalNo;

import java.util.UUID;

/**
 * 审批单编号生成器（无状态领域服务）。
 *
 * <p>普通审批单前缀 {@code AP}，注册审核单前缀 {@code RG}，与旧实现保持一致。</p>
 */
public class ApprovalNoGenerator {

    public ApprovalNo nextApproval() {
        return ApprovalNo.of("AP" + System.currentTimeMillis()
                + UUID.randomUUID().toString().substring(0, 4).toUpperCase());
    }

    public ApprovalNo nextRegister() {
        return ApprovalNo.of("RG" + System.currentTimeMillis()
                + UUID.randomUUID().toString().substring(0, 4).toUpperCase());
    }
}
