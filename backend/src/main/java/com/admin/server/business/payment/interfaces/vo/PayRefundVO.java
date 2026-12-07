package com.admin.server.business.payment.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 支付退款单响应视图。
 */
@Data
public class PayRefundVO {

    private Long id;
    private String refundNo;
    private String orderNo;
    private String payType;
    private Long refundCents;
    private Long totalCents;
    private String refundAmount;
    private String totalAmount;
    private String reason;
    private String status;
    private String channelRefundId;
    private String failMsg;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime refundedTime;
    private LocalDateTime createTime;
}
