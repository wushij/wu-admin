package com.admin.server.business.payment.infrastructure.persistence.mapper;

import com.admin.server.business.payment.infrastructure.persistence.po.PayOrderPO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * 支付订单 Mapper。
 */
@Mapper
public interface PayOrderMapper extends BaseMapper<PayOrderPO> {

    /**
     * 幂等标记支付成功：仅 PENDING 且渠道与应收金额匹配的记录会被更新，防止已退款/已支付或篡改金额被逆向覆盖。
     */
    @Update("UPDATE sys_pay_order SET status = 'PAID', pay_type = #{payType}, "
            + "transaction_id = #{transactionId}, "
            + "amount = CASE WHEN amount_cents IS NULL OR amount_cents <= 0 THEN #{amount} ELSE amount END, "
            + "amount_cents = CASE WHEN amount_cents IS NULL OR amount_cents <= 0 THEN #{amountCents} ELSE amount_cents END, "
            + "paid_time = NOW(), update_time = NOW() "
            + "WHERE order_no = #{orderNo} AND status = 'PENDING' AND deleted = 0 "
            + "AND (pay_type IS NULL OR pay_type = '' OR pay_type = #{payType}) "
            + "AND (amount_cents IS NULL OR amount_cents <= 0 OR amount_cents = #{amountCents})")
    int markPaidIfPending(@Param("orderNo") String orderNo,
                          @Param("payType") String payType,
                          @Param("transactionId") String transactionId,
                          @Param("amount") String amount,
                          @Param("amountCents") long amountCents);

    /**
     * 原子抢占订单进入退款中状态：仅 PAID 或 PARTIAL_REFUNDED 允许转入 REFUNDING。
     */
    @Update("UPDATE sys_pay_order SET status = 'REFUNDING', latest_refund_no = #{refundNo}, "
            + "latest_refund_status = 'PROCESSING', update_time = NOW() "
            + "WHERE order_no = #{orderNo} AND status IN ('PAID', 'PARTIAL_REFUNDED') AND deleted = 0")
    int markRefundingIfEligible(@Param("orderNo") String orderNo,
                                @Param("refundNo") String refundNo);

    /**
     * 当退款失败或关闭时，将 REFUNDING 回退为 PAID 或 PARTIAL_REFUNDED。
     */
    @Update("UPDATE sys_pay_order SET status = CASE WHEN refunded_cents > 0 THEN 'PARTIAL_REFUNDED' ELSE 'PAID' END, "
            + "latest_refund_no = #{refundNo}, latest_refund_status = #{latestRefundStatus}, update_time = NOW() "
            + "WHERE order_no = #{orderNo} AND status = 'REFUNDING' AND deleted = 0")
    int revertFromRefunding(@Param("orderNo") String orderNo,
                            @Param("refundNo") String refundNo,
                            @Param("latestRefundStatus") String latestRefundStatus);

    /**
     * 原子累加已退金额并收敛订单终态，数据库层保护累计退款不超过实付金额。
     */
    @Update("UPDATE sys_pay_order SET "
            + "refunded_cents = refunded_cents + #{refundCents}, "
            + "status = CASE WHEN refunded_cents + #{refundCents} >= amount_cents THEN 'REFUNDED' ELSE 'PARTIAL_REFUNDED' END, "
            + "latest_refund_no = #{refundNo}, "
            + "latest_refund_status = 'SUCCESS', "
            + "refund_time = NOW(), "
            + "update_time = NOW() "
            + "WHERE order_no = #{orderNo} AND deleted = 0 AND refunded_cents + #{refundCents} <= amount_cents")
    int applyRefundSuccess(@Param("orderNo") String orderNo,
                           @Param("refundNo") String refundNo,
                           @Param("refundCents") long refundCents);

    /**
     * 同步更新订单关联的最新退款单状态（如异常态 ABNORMAL）。
     */
    @Update("UPDATE sys_pay_order SET latest_refund_no = #{refundNo}, latest_refund_status = #{latestRefundStatus}, "
            + "update_time = NOW() WHERE order_no = #{orderNo} AND deleted = 0")
    int updateLatestRefundStatus(@Param("orderNo") String orderNo,
                                 @Param("refundNo") String refundNo,
                                 @Param("latestRefundStatus") String latestRefundStatus);
}
