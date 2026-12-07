package com.admin.server.business.payment.application.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 支付订单应用层记录。
 */
@Data
public class PayOrderRecord {

    private Long id;
    private String orderNo;
    private String payType;
    private String subject;
    /** PENDING / PAID / REFUNDING / PARTIAL_REFUNDED / REFUNDED / CLOSED */
    private String status;
    private String transactionId;
    /** 实付金额（元，保留两位小数） */
    private String amount;
    /** 实付金额（分） */
    private Long amountCents;
    /** 已退款金额（分） */
    private Long refundedCents;
    /** 剩余可退金额（分） */
    private Long refundableCents;
    /** 已退款金额（元） */
    private String refundedAmount;
    /** 剩余可退金额（元） */
    private String refundableAmount;
    /** 最近一次退款单号 */
    private String latestRefundNo;
    /** 最近一次退款状态 */
    private String latestRefundStatus;
    /** 当前是否允许发起退款 */
    private Boolean refundable;
    private LocalDateTime createTime;
    private LocalDateTime paidTime;
    private LocalDateTime refundTime;
}
