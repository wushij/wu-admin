package com.admin.server.business.payment.application.service;

import com.admin.server.business.payment.application.dto.GatewayPayQueryResult;
import com.admin.server.business.payment.application.dto.PayOrderPageCriteria;
import com.admin.server.business.payment.application.dto.PayOrderRecord;
import com.admin.server.business.payment.application.port.PayOrderStorePort;
import com.admin.server.business.payment.application.port.PaymentGatewayPort;
import com.admin.server.common.core.PageResult;
import com.admin.server.shared.domain.exception.DomainException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("PayOrderAppService 订单回调防篡改单元测试")
class PayOrderAppServiceTest {

    @Mock
    private PayOrderStorePort payOrderStorePort;
    @Mock
    private PaymentGatewayPort paymentGatewayPort;
    @Mock
    private PayRefundAppService payRefundAppService;

    private PayOrderAppService service;

    @BeforeEach
    void setUp() {
        service = new PayOrderAppService(payOrderStorePort, paymentGatewayPort, payRefundAppService);
    }

    @Test
    @DisplayName("回调入账必须校验本地订单存在、渠道一致且实付金额一致")
    void onPayNotifySuccess_enforcesOrderChannelAndAmount() {
        when(payOrderStorePort.get("UNKNOWN_1")).thenReturn(null);
        DomainException notFound = assertThrows(DomainException.class,
                () -> service.onPayNotifySuccess("UNKNOWN_1", "wechat", "TX1", 100L));
        assertEquals(404, notFound.getCode());

        PayOrderRecord order = pendingOrder("WX2001", "wechat", 100L);
        when(payOrderStorePort.get("WX2001")).thenReturn(order);

        assertThrows(DomainException.class,
                () -> service.onPayNotifySuccess("WX2001", "alipay", "TX2", 100L));
        assertThrows(DomainException.class,
                () -> service.onPayNotifySuccess("WX2001", "wechat", "TX2", 1L));
        verify(payOrderStorePort, never()).markPaid(anyString(), anyString(), anyString(), anyLong());

        service.onPayNotifySuccess("WX2001", "wechat", "TX2", 100L);
        verify(payOrderStorePort).markPaid("WX2001", "wechat", "TX2", 100L);
    }

    @Test
    @DisplayName("已支付订单重复回调直接幂等返回，不再写库")
    void onPayNotifySuccess_paidOrderShortCircuits() {
        PayOrderRecord paid = pendingOrder("WX2002", "wechat", 100L);
        paid.setStatus("PAID");
        when(payOrderStorePort.get("WX2002")).thenReturn(paid);

        service.onPayNotifySuccess("WX2002", "wechat", "TX3", 100L);

        verify(payOrderStorePort, never()).markPaid(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("主动查单发现渠道返回金额与订单不一致时拒绝入账")
    void syncOrderStatus_blocksAmountMismatch() {
        PayOrderRecord order = pendingOrder("ALI2001", "alipay", 100L);
        when(payOrderStorePort.get("ALI2001")).thenReturn(order);
        when(paymentGatewayPort.isSupported("alipay")).thenReturn(true);
        when(paymentGatewayPort.queryOrder("alipay", "ALI2001")).thenReturn(
                GatewayPayQueryResult.builder()
                        .paid(true)
                        .orderNo("ALI2001")
                        .payType("alipay")
                        .transactionId("TX_ALI")
                        .amountCents(1L)
                        .build());

        PayOrderRecord res = service.syncOrderStatus("ALI2001");

        assertEquals("PENDING", res.getStatus());
        verify(payOrderStorePort, never()).markPaid(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("分页列表只读本地库：存在退款中订单也不调网关")
    void pageOrders_doesNotCallGateway() {
        PayOrderRecord refunding = pendingOrder("WX3001", "wechat", 100L);
        refunding.setStatus("REFUNDING");
        refunding.setLatestRefundNo("RF3001");
        when(payOrderStorePort.page(any(PayOrderPageCriteria.class)))
                .thenReturn(PageResult.of(List.of(refunding), 1L));

        PageResult<PayOrderRecord> page = service.pageOrders(new PayOrderPageCriteria());

        assertEquals(1, page.getList().size());
        verify(paymentGatewayPort, never()).queryOrder(anyString(), anyString());
        verify(paymentGatewayPort, never()).queryRefund(anyString(), anyString(), anyString());
        verify(payRefundAppService, never()).syncRefundStatus(anyString());
        // 只查询一次，不再因同步结果二次回查
        verify(payOrderStorePort, times(1)).page(any(PayOrderPageCriteria.class));
    }

    @Test
    @DisplayName("最近订单列表只读本地库：不触发退款同步")
    void listRecentOrders_doesNotCallGateway() {
        PayOrderRecord refunding = pendingOrder("WX3002", "wechat", 100L);
        refunding.setStatus("REFUNDING");
        refunding.setLatestRefundNo("RF3002");
        when(payOrderStorePort.listRecent(20)).thenReturn(List.of(refunding));

        List<PayOrderRecord> records = service.listRecentOrders(20);

        assertEquals(1, records.size());
        verify(paymentGatewayPort, never()).queryOrder(anyString(), anyString());
        verify(payRefundAppService, never()).syncRefundStatus(anyString());
        verify(payOrderStorePort, times(1)).listRecent(20);
    }

    private PayOrderRecord pendingOrder(String orderNo, String payType, long cents) {
        PayOrderRecord order = new PayOrderRecord();
        order.setOrderNo(orderNo);
        order.setPayType(payType);
        order.setStatus("PENDING");
        order.setAmountCents(cents);
        return order;
    }
}
