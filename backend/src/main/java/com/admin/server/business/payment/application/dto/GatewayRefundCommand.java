package com.admin.server.business.payment.application.dto;

import lombok.Builder;
import lombok.Getter;

/**
 * 网关退款请求参数（金额统一以分为单位）。
 */
@Getter
@Builder
public class GatewayRefundCommand {

    private final String orderNo;
    private final String refundNo;
    private final String transactionId;
    private final long refundCents;
    private final long totalCents;
    private final String reason;
}
