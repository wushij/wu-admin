package com.admin.server.business.payment.application.dto;

import lombok.Builder;
import lombok.Getter;

/**
 * 网关查单结果（防腐 DTO，隔离微信/支付宝原生响应）。
 */
@Getter
@Builder
public class GatewayPayQueryResult {

    private final boolean paid;
    private final String orderNo;
    private final String payType;
    private final String transactionId;
    private final long amountCents;
    private final String channelStatus;
}
