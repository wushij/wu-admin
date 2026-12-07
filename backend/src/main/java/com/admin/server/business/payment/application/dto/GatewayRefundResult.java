package com.admin.server.business.payment.application.dto;

import com.admin.server.business.payment.domain.model.PayRefundStatus;
import lombok.Builder;
import lombok.Getter;

/**
 * 网关退款响应 / 查退结果（防腐 DTO）。
 */
@Getter
@Builder
public class GatewayRefundResult {

    private final PayRefundStatus status;
    private final String refundNo;
    private final String orderNo;
    private final String channelRefundId;
    private final Long refundCents;
    private final String message;
}
