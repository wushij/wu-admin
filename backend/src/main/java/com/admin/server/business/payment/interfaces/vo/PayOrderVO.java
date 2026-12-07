package com.admin.server.business.payment.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 支付订单响应视图。
 */
@Data
public class PayOrderVO {

    private Long id;
    private String orderNo;
    private String payType;
    private String subject;
    private String status;
    private String transactionId;
    private String amount;
    private Long amountCents;
    private Long refundedCents;
    private Long refundableCents;
    private String refundedAmount;
    private String refundableAmount;
    private String latestRefundNo;
    private String latestRefundStatus;
    private Boolean refundable;
    private LocalDateTime createTime;
    private LocalDateTime paidTime;
    private LocalDateTime refundTime;
}
