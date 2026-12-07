package com.admin.server.business.payment.infrastructure.client.gateway;

import com.admin.server.business.payment.application.dto.GatewayPayQueryResult;
import com.admin.server.business.payment.application.dto.GatewayRefundCommand;
import com.admin.server.business.payment.application.dto.GatewayRefundResult;
import com.admin.server.business.payment.application.port.PayOrderStorePort;
import com.admin.server.business.payment.application.port.PayService;
import com.admin.server.business.payment.application.port.PaymentGatewayPort;
import com.admin.server.shared.domain.exception.DomainException;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 支付网关工厂与门面实现。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayServiceFactory implements PaymentGatewayPort {

    private final List<PayService> payServices;
    private final PayOrderStorePort payOrderStorePort;

    private final Map<String, PayService> serviceMap = new HashMap<>();

    @PostConstruct
    public void init() {
        for (PayService service : payServices) {
            serviceMap.put(service.getPayType(), service);
            log.info("注册支付服务: {} - {}", service.getPayType(), service.getPayTypeName());
        }
    }

    public PayService getService(String payType) {
        String key = payType == null ? "" : payType.trim().toLowerCase();
        PayService service = serviceMap.get(key);
        if (service == null) {
            throw new DomainException(400, "不支持的支付类型: " + payType);
        }
        return service;
    }

    @Override
    public boolean isSupported(String payType) {
        return payType != null && serviceMap.containsKey(payType.trim().toLowerCase());
    }

    @Override
    public Map<String, String> createTestOrder(String payType) {
        String normalizedType = payType.trim().toLowerCase();
        Map<String, String> result = getService(normalizedType).createTestOrder();
        payOrderStorePort.registerPending(result.get("orderNo"), normalizedType, "支付测试订单", 1L);
        return result;
    }

    @Override
    public GatewayPayQueryResult queryOrder(String payType, String orderNo) {
        return getService(payType).queryOrder(orderNo);
    }

    @Override
    public GatewayRefundResult refund(String payType, GatewayRefundCommand command) {
        return getService(payType).refund(command);
    }

    @Override
    public GatewayRefundResult queryRefund(String payType, String orderNo, String refundNo) {
        return getService(payType).queryRefund(orderNo, refundNo);
    }
}
