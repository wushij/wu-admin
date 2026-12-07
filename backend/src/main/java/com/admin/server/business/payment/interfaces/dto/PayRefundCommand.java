package com.admin.server.business.payment.interfaces.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 原路退款请求参数。
 */
@Data
public class PayRefundCommand {

    /**
     * 退款金额（元，如 "0.01"）；为空则默认退全部剩余可退金额。
     */
    private String refundAmount;

    /**
     * 退款原因。
     */
    @Size(max = 255, message = "退款原因最多 255 个字符")
    private String reason;
}
