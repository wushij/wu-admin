package com.admin.server.business.payment.infrastructure.client;

import com.admin.server.business.payment.infrastructure.client.gateway.PayServiceFactory;
import com.admin.server.platform.config.api.PaymentTestPort;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 支付测试契约实现：把配置中心的测试请求转给支付网关工厂。
 */
@Component
public class PaymentTestClient implements PaymentTestPort {

    private final PayServiceFactory payServiceFactory;

    public PaymentTestClient(PayServiceFactory payServiceFactory) {
        this.payServiceFactory = payServiceFactory;
    }

    @Override
    public boolean isSupported(String payType) {
        return payServiceFactory.isSupported(payType);
    }

    @Override
    public Map<String, String> createTestOrder(String payType) {
        return payServiceFactory.createTestOrder(payType);
    }
}
