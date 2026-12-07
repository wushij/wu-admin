package com.admin.server.business.payment.application.port;

import com.admin.server.business.payment.application.dto.GatewayPayQueryResult;
import com.admin.server.business.payment.application.dto.GatewayRefundCommand;
import com.admin.server.business.payment.application.dto.GatewayRefundResult;

import java.util.Map;

/**
 * 支付网关契约。
 *
 * <p>调用方（如配置中心的「测试支付」与退款用例服务）只依赖本接口，不直接认识
 * {@code PayServiceFactory} 与具体渠道实现；新增渠道时只需实现 {@link PayService}
 * 并注册到工厂。</p>
 */
public interface PaymentGatewayPort {

    /**
     * 是否支持指定支付方式。
     */
    boolean isSupported(String payType);

    /**
     * 创建测试支付订单，返回订单号与二维码等内容。
     */
    Map<String, String> createTestOrder(String payType);

    /**
     * 主动向支付平台查单。
     */
    GatewayPayQueryResult queryOrder(String payType, String orderNo);

    /**
     * 向支付平台发起原路退款。
     */
    GatewayRefundResult refund(String payType, GatewayRefundCommand command);

    /**
     * 主动向支付平台查询退款进度。
     */
    GatewayRefundResult queryRefund(String payType, String orderNo, String refundNo);
}
