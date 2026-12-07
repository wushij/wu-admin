package com.admin.server.business.payment.application.port;

import com.admin.server.business.payment.application.dto.PayOrderPageCriteria;
import com.admin.server.business.payment.application.dto.PayOrderRecord;
import com.admin.server.common.core.PageResult;

import java.util.List;

/**
 * 支付订单持久化端口。
 */
public interface PayOrderStorePort {

    /**
     * 登记待支付订单（幂等）。
     */
    void registerPending(String orderNo, String payType, String subject, long amountCents);

    /**
     * 标记支付成功（仅 PENDING 可转为 PAID，幂等）。
     */
    void markPaid(String orderNo, String payType, String transactionId, long amountCents);

    /**
     * 原子抢占订单进入退款中状态（仅 PAID 或 PARTIAL_REFUNDED 可转入 REFUNDING）。
     *
     * @return {@code true} 表示抢占成功，{@code false} 表示状态已变化或并发冲突
     */
    boolean markRefunding(String orderNo, String refundNo);

    /**
     * 当退款单创建/执行失败或关闭时，回退订单状态至 PAID 或 PARTIAL_REFUNDED。
     */
    void revertFromRefunding(String orderNo, String refundNo, String latestRefundStatus);

    /**
     * 原子累加已退金额并更新订单状态为 PARTIAL_REFUNDED 或 REFUNDED。
     */
    void applyRefundSuccess(String orderNo, String refundNo, long refundCents);

    /**
     * 同步更新订单关联的最新退款单状态（如 ABNORMAL）。
     */
    void updateLatestRefundStatus(String orderNo, String refundNo, String latestRefundStatus);

    PayOrderRecord get(String orderNo);

    List<PayOrderRecord> listRecent(int limit);

    PageResult<PayOrderRecord> page(PayOrderPageCriteria criteria);
}
