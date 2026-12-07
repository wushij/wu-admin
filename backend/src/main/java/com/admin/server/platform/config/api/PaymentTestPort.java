package com.admin.server.platform.config.api;

import java.util.Map;

/**
 * 支付连通性测试契约（消费方定义，支付业务实现）。
 *
 * <p>配置中心只负责「发起测试」，不感知微信/支付宝网关实现；
 * 编译期底座不依赖任何 business 包。</p>
 */
public interface PaymentTestPort {

    boolean isSupported(String payType);

    /**
     * 创建测试订单，返回订单号、二维码等渠道自定义字段。
     */
    Map<String, String> createTestOrder(String payType);
}
