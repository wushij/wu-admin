package com.admin.server.business.payment.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 支付退款单持久化对象。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_pay_refund")
public class PayRefundPO extends BaseDO {

    /** 商户退款单号（唯一） */
    private String refundNo;

    /** 关联业务订单号 */
    private String orderNo;

    /** 支付渠道：wechat/alipay */
    private String payType;

    /** 本次退款金额（分） */
    private Long refundCents;

    /** 原订单实付总金额（分） */
    private Long totalCents;

    /** 退款原因 */
    private String reason;

    /** 状态：PROCESSING/SUCCESS/FAILED/CLOSED/ABNORMAL */
    private String status;

    /** 第三方退款流水号 */
    private String channelRefundId;

    /** 失败或异常说明 */
    private String failMsg;

    /** 发起操作人ID */
    private Long operatorId;

    /** 发起操作人名称 */
    private String operatorName;

    /** 退款成功时间 */
    private LocalDateTime refundedTime;
}
