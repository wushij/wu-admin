package com.admin.server.business.payment.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 支付订单持久化对象。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_pay_order")
public class PayOrderPO extends BaseDO {

    /** 业务订单号，唯一 */
    private String orderNo;

    /** 支付方式：wechat/alipay */
    private String payType;

    /** 订单标题 */
    private String subject;

    /** 状态：PENDING/PAID/REFUNDING/PARTIAL_REFUNDED/REFUNDED/CLOSED */
    private String status;

    /** 第三方交易号 */
    private String transactionId;

    /** 金额（元，字符串保留原始精度） */
    private String amount;

    /** 实付金额（分） */
    private Long amountCents;

    /** 累计已退款金额（分） */
    private Long refundedCents;

    /** 最近一次退款单号 */
    private String latestRefundNo;

    /** 最近一次退款状态 */
    private String latestRefundStatus;

    /** 支付时间 */
    private LocalDateTime paidTime;

    /** 最近退款成功时间 */
    private LocalDateTime refundTime;
}
