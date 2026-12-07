package com.admin.server.business.payment.application.port;

import com.admin.server.business.payment.application.dto.GatewayPayQueryResult;
import com.admin.server.business.payment.application.dto.GatewayRefundCommand;
import com.admin.server.business.payment.application.dto.GatewayRefundResult;

import java.util.Map;

/**
 * 支付渠道服务接口（微信 / 支付宝统一适配契约）。
 */
public interface PayService {

    Map<String, String> createTestOrder();

    /**
     * 主动向支付平台查询订单状态。
     */
    GatewayPayQueryResult queryOrder(String orderNo);

    /**
     * 向支付平台发起原路退款申请。
     */
    GatewayRefundResult refund(GatewayRefundCommand command);

    /**
     * 主动向支付平台查询单笔退款结果。
     */
    GatewayRefundResult queryRefund(String orderNo, String refundNo);

    String getPayType();

    String getPayTypeName();
}
