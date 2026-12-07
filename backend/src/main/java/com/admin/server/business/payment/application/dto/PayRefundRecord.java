package com.admin.server.business.payment.application.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 支付退款单应用层记录。
 */
@Data
public class PayRefundRecord {

    private Long id;
    private String refundNo;
    private String orderNo;
    private String payType;
    private Long refundCents;
    private Long totalCents;
    private String refundAmount;
    private String totalAmount;
    private String reason;
    /** PROCESSING / SUCCESS / FAILED / CLOSED / ABNORMAL */
    private String status;
    private String channelRefundId;
    private String failMsg;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime refundedTime;
    private LocalDateTime createTime;
}
