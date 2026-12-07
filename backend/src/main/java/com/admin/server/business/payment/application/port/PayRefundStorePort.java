package com.admin.server.business.payment.application.port;

import com.admin.server.business.payment.application.dto.PayRefundRecord;

import java.util.List;

/**
 * 支付退款单持久化端口。
 */
public interface PayRefundStorePort {

    void createProcessing(PayRefundRecord record);

    /**
     * 失败的退款单原子抢占重置为 PROCESSING（用于重试）。
     */
    boolean markRetrying(String refundNo);

    /**
     * 更新第三方退款单号与处理中状态（仅 PROCESSING 可更新）。
     */
    void markProcessingWithChannelId(String refundNo, String channelRefundId);

    /**
     * 标记退款失败。
     */
    void markFailed(String refundNo, String status, String failMsg);

    /**
     * 幂等标记退款成功：仅非 SUCCESS 的退款单会被更新。
     *
     * @return {@code true} 表示本次成功从非 SUCCESS 转为 SUCCESS；{@code false} 表示之前已经成功（幂等跳过）
     */
    boolean markSuccessIfNotDone(String refundNo, String channelRefundId);

    PayRefundRecord getByRefundNo(String refundNo);

    List<PayRefundRecord> listByOrderNo(String orderNo);

    boolean existsInProgressByOrderNo(String orderNo);
}
