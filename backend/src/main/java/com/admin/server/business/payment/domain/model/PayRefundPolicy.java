package com.admin.server.business.payment.domain.model;

import com.admin.server.shared.domain.exception.DomainException;

/**
 * 支付退款业务规则与不变量校验（纯领域，零框架依赖）。
 */
public final class PayRefundPolicy {

    /** 微信 APIv3 对退款原因字段的长度上限（字符数） */
    public static final int GATEWAY_REASON_MAX_LEN = 80;
    public static final int REASON_MIN_LEN = 2;

    private PayRefundPolicy() {
    }

    /**
     * 校验订单状态与余额是否允许发起退款，并返回实际应退金额（分）。
     *
     * @param statusRaw      当前订单状态码
     * @param payTypeRaw     支付渠道
     * @param totalCents     实付总金额（分）
     * @param refundedCents  已成功退款累计金额（分）
     * @param requestCents   申请退款金额（分），为 {@code null} 时代表退全部剩余可退金额
     * @return 规范化后的本次退款金额（分）
     */
    public static long validateAndResolveRefundCents(String statusRaw,
                                                     String payTypeRaw,
                                                     long totalCents,
                                                     long refundedCents,
                                                     Long requestCents) {
        PayChannelType channel = PayChannelType.fromCode(payTypeRaw);
        if (channel == null) {
            throw new DomainException(400, "该支付渠道不支持原路退款: " + payTypeRaw);
        }
        PayOrderStatus status = PayOrderStatus.fromCode(statusRaw);
        if (status == null || !status.allowsRefund()) {
            if (status == PayOrderStatus.REFUNDING) {
                throw new DomainException(409, "当前订单正在退款处理中，请勿重复提交");
            }
            if (status == PayOrderStatus.REFUNDED) {
                throw new DomainException(400, "该订单已完成全额退款");
            }
            throw new DomainException(400, "当前订单状态不允许退款");
        }
        if (totalCents <= 0) {
            throw new DomainException(400, "订单实付金额异常，无法原路退款");
        }
        long remainingCents = totalCents - Math.max(0L, refundedCents);
        if (remainingCents <= 0) {
            throw new DomainException(400, "订单可退余额已为 0");
        }
        long targetCents = requestCents != null ? requestCents : remainingCents;
        if (targetCents <= 0) {
            throw new DomainException(400, "退款金额必须大于 0");
        }
        if (targetCents > remainingCents) {
            throw new DomainException(400, "退款金额不能超过剩余可退金额（¥" + MoneyCents.centsToYuan(remainingCents) + "）");
        }
        return targetCents;
    }

    /**
     * 校验并规范化退款原因。
     */
    public static String normalizeReason(String rawReason) {
        String reason = rawReason == null ? "" : rawReason.trim();
        if (reason.isEmpty()) {
            return "后台管理员发起原路退款";
        }
        if (reason.length() < REASON_MIN_LEN) {
            throw new DomainException(400, "退款原因至少需要 " + REASON_MIN_LEN + " 个字符");
        }
        if (reason.length() > 255) {
            return reason.substring(0, 255);
        }
        return reason;
    }

    /**
     * 截断传给第三方网关的退款原因（不超过 80 字符）。
     */
    public static String truncateGatewayReason(String reason) {
        String normalized = normalizeReason(reason);
        if (normalized.length() <= GATEWAY_REASON_MAX_LEN) {
            return normalized;
        }
        return normalized.substring(0, GATEWAY_REASON_MAX_LEN);
    }

    /**
     * 计算退款成功后的订单终态：全额退完为 {@code REFUNDED}，否则为 {@code PARTIAL_REFUNDED}。
     */
    public static PayOrderStatus resolveOrderStatusAfterRefund(long totalCents, long newRefundedCents) {
        if (newRefundedCents >= totalCents) {
            return PayOrderStatus.REFUNDED;
        }
        return PayOrderStatus.PARTIAL_REFUNDED;
    }
}
