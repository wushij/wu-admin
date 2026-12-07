package com.admin.server.business.payment.application.service;

import com.admin.server.business.payment.application.dto.GatewayRefundCommand;
import com.admin.server.business.payment.application.dto.GatewayRefundResult;
import com.admin.server.business.payment.application.dto.PayOrderRecord;
import com.admin.server.business.payment.application.dto.PayRefundRecord;
import com.admin.server.business.payment.application.port.PayOrderStorePort;
import com.admin.server.business.payment.application.port.PayRefundStorePort;
import com.admin.server.business.payment.application.port.PaymentGatewayPort;
import com.admin.server.business.payment.domain.model.PayRefundStatus;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("PayRefundAppService 退款应用服务测试")
class PayRefundAppServiceTest {

    @Mock
    private PayOrderStorePort payOrderStorePort;
    @Mock
    private PayRefundStorePort payRefundStorePort;
    @Mock
    private PaymentGatewayPort paymentGatewayPort;

    private PayRefundAppService service;
    private final Actor actor = new Actor(1L, "admin", "管理员", true);

    @BeforeEach
    void setUp() {
        TransactionTemplate directTxTemplate = new TransactionTemplate() {
            @Override
            public <T> T execute(TransactionCallback<T> action) throws TransactionException {
                return action.doInTransaction(new SimpleTransactionStatus());
            }

            @Override
            public void executeWithoutResult(Consumer<TransactionStatus> action) throws TransactionException {
                action.accept(new SimpleTransactionStatus());
            }
        };
        service = new PayRefundAppService(payOrderStorePort, payRefundStorePort, paymentGatewayPort, directTxTemplate);
    }

    @Test
    @DisplayName("全额退款成功：原子抢占 -> 网关返回 SUCCESS -> 幂等累加已退金额")
    void applyRefund_immediateSuccess() {
        PayOrderRecord order = paidOrder("ALI1001", "alipay", 100L);
        when(payOrderStorePort.get("ALI1001")).thenReturn(order);
        when(paymentGatewayPort.isSupported("alipay")).thenReturn(true);
        when(payRefundStorePort.existsInProgressByOrderNo("ALI1001")).thenReturn(false);
        when(payOrderStorePort.markRefunding(eq("ALI1001"), anyString())).thenReturn(true);
        when(paymentGatewayPort.refund(eq("alipay"), any(GatewayRefundCommand.class))).thenReturn(
                GatewayRefundResult.builder()
                        .status(PayRefundStatus.SUCCESS)
                        .orderNo("ALI1001")
                        .channelRefundId("20261206001")
                        .build());
        when(payRefundStorePort.markSuccessIfNotDone(anyString(), eq("20261206001"))).thenReturn(true);
        PayRefundRecord saved = new PayRefundRecord();
        saved.setOrderNo("ALI1001");
        saved.setStatus("SUCCESS");
        when(payRefundStorePort.getByRefundNo(anyString())).thenReturn(saved);

        PayRefundRecord result = service.applyRefund("ALI1001", 100L, "测试退款", actor);

        assertNotNull(result);
        assertEquals("SUCCESS", result.getStatus());
        verify(payOrderStorePort).applyRefundSuccess(eq("ALI1001"), anyString(), eq(100L));
        verify(payOrderStorePort, never()).revertFromRefunding(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("网关返回 PROCESSING：保持退款中状态并记录通道流水号")
    void applyRefund_processing() {
        PayOrderRecord order = paidOrder("WX1001", "wechat", 1L);
        when(payOrderStorePort.get("WX1001")).thenReturn(order);
        when(paymentGatewayPort.isSupported("wechat")).thenReturn(true);
        when(payRefundStorePort.existsInProgressByOrderNo("WX1001")).thenReturn(false);
        when(payOrderStorePort.markRefunding(eq("WX1001"), anyString())).thenReturn(true);
        when(paymentGatewayPort.refund(eq("wechat"), any(GatewayRefundCommand.class))).thenReturn(
                GatewayRefundResult.builder()
                        .status(PayRefundStatus.PROCESSING)
                        .orderNo("WX1001")
                        .channelRefundId("5000000038")
                        .build());
        PayRefundRecord saved = new PayRefundRecord();
        saved.setStatus("PROCESSING");
        when(payRefundStorePort.getByRefundNo(anyString())).thenReturn(saved);

        PayRefundRecord result = service.applyRefund("WX1001", null, "微信异步处理中", actor);

        assertEquals("PROCESSING", result.getStatus());
        verify(payRefundStorePort).markProcessingWithChannelId(anyString(), eq("5000000038"));
        verify(payOrderStorePort, never()).applyRefundSuccess(anyString(), anyString(), anyLong());
        verify(payOrderStorePort, never()).revertFromRefunding(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("网关拒绝退款：标记退款单 FAILED 且回退订单状态，并抛出明确错误")
    void applyRefund_gatewayFailureRevertsOrderStatus() {
        PayOrderRecord order = paidOrder("WX1002", "wechat", 100L);
        when(payOrderStorePort.get("WX1002")).thenReturn(order);
        when(paymentGatewayPort.isSupported("wechat")).thenReturn(true);
        when(payRefundStorePort.existsInProgressByOrderNo("WX1002")).thenReturn(false);
        when(payOrderStorePort.markRefunding(eq("WX1002"), anyString())).thenReturn(true);
        when(paymentGatewayPort.refund(eq("wechat"), any(GatewayRefundCommand.class))).thenReturn(
                GatewayRefundResult.builder()
                        .status(PayRefundStatus.FAILED)
                        .orderNo("WX1002")
                        .message("基本账户余额不足")
                        .build());

        DomainException ex = assertThrows(DomainException.class,
                () -> service.applyRefund("WX1002", 100L, "测试余额不足回滚", actor));

        assertEquals(400, ex.getCode());
        assertEquals("基本账户余额不足", ex.getMessage());
        verify(payRefundStorePort).markFailed(anyString(), eq("FAILED"), eq("基本账户余额不足"));
        verify(payOrderStorePort).revertFromRefunding(eq("WX1002"), anyString(), eq("FAILED"));
    }

    @Test
    @DisplayName("网关抛出未知异常：结果未知保持 PROCESSING，不回退订单")
    void applyRefund_unknownExceptionKeepsProcessing() {
        PayOrderRecord order = paidOrder("WX1004", "wechat", 100L);
        when(payOrderStorePort.get("WX1004")).thenReturn(order);
        when(paymentGatewayPort.isSupported("wechat")).thenReturn(true);
        when(payRefundStorePort.existsInProgressByOrderNo("WX1004")).thenReturn(false);
        when(payOrderStorePort.markRefunding(eq("WX1004"), anyString())).thenReturn(true);
        when(paymentGatewayPort.refund(eq("wechat"), any(GatewayRefundCommand.class)))
                .thenThrow(new RuntimeException("connection reset"));
        PayRefundRecord saved = new PayRefundRecord();
        saved.setStatus("PROCESSING");
        when(payRefundStorePort.getByRefundNo(anyString())).thenReturn(saved);

        PayRefundRecord result = service.applyRefund("WX1004", 100L, "网络中断", actor);

        assertEquals("PROCESSING", result.getStatus());
        verify(payRefundStorePort, never()).markFailed(anyString(), anyString(), anyString());
        verify(payOrderStorePort, never()).revertFromRefunding(anyString(), anyString(), anyString());
        verify(payOrderStorePort).updateLatestRefundStatus(eq("WX1004"), anyString(), eq("PROCESSING"));
    }

    @Test
    @DisplayName("网关前置校验失败：明确 FAILED 并回退订单")
    void applyRefund_domainExceptionRevertsOrderStatus() {
        PayOrderRecord order = paidOrder("WX1005", "wechat", 100L);
        when(payOrderStorePort.get("WX1005")).thenReturn(order);
        when(paymentGatewayPort.isSupported("wechat")).thenReturn(true);
        when(payRefundStorePort.existsInProgressByOrderNo("WX1005")).thenReturn(false);
        when(payOrderStorePort.markRefunding(eq("WX1005"), anyString())).thenReturn(true);
        when(paymentGatewayPort.refund(eq("wechat"), any(GatewayRefundCommand.class)))
                .thenThrow(new DomainException(400, "微信支付配置不完整"));

        DomainException ex = assertThrows(DomainException.class,
                () -> service.applyRefund("WX1005", 100L, "配置缺失", actor));

        assertEquals("微信支付配置不完整", ex.getMessage());
        verify(payRefundStorePort).markFailed(anyString(), eq("FAILED"), eq("微信支付配置不完整"));
        verify(payOrderStorePort).revertFromRefunding(eq("WX1005"), anyString(), eq("FAILED"));
    }

    @Test
    @DisplayName("并发抢退冲突：markRefunding 返回 false 时拒绝且不调网关")
    void applyRefund_concurrentLockConflictRejects() {
        PayOrderRecord order = paidOrder("WX1003", "wechat", 100L);
        when(payOrderStorePort.get("WX1003")).thenReturn(order);
        when(paymentGatewayPort.isSupported("wechat")).thenReturn(true);
        when(payRefundStorePort.existsInProgressByOrderNo("WX1003")).thenReturn(false);
        when(payOrderStorePort.markRefunding(eq("WX1003"), anyString())).thenReturn(false);

        DomainException ex = assertThrows(DomainException.class,
                () -> service.applyRefund("WX1003", 100L, "并发测试", actor));

        assertEquals(409, ex.getCode());
        verify(paymentGatewayPort, never()).refund(anyString(), any());
        verify(payRefundStorePort, never()).createProcessing(any());
    }

    @Test
    @DisplayName("异步退款成功通知：重复通知幂等，不会重复累加退款金额")
    void onRefundNotify_idempotent() {
        PayRefundRecord refund = new PayRefundRecord();
        refund.setRefundNo("RF9001");
        refund.setOrderNo("WX1004");
        refund.setRefundCents(50L);
        refund.setStatus("PROCESSING");
        when(payRefundStorePort.getByRefundNo("RF9001")).thenReturn(refund);
        when(payRefundStorePort.markSuccessIfNotDone("RF9001", "5001"))
                .thenReturn(true)
                .thenReturn(false);

        service.onRefundNotify("RF9001", "WX1004", PayRefundStatus.SUCCESS, "5001", null);
        service.onRefundNotify("RF9001", "WX1004", PayRefundStatus.SUCCESS, "5001", null);

        verify(payOrderStorePort).applyRefundSuccess("WX1004", "RF9001", 50L);
    }

    @Test
    @DisplayName("主动查询退款进度：PROCESSING 查退返回 SUCCESS 后收敛订单")
    void syncRefundStatus_convergesToSuccess() {
        PayRefundRecord processing = new PayRefundRecord();
        processing.setRefundNo("RF9003");
        processing.setOrderNo("WX1005");
        processing.setPayType("wechat");
        processing.setRefundCents(1L);
        processing.setStatus("PROCESSING");

        PayRefundRecord done = new PayRefundRecord();
        done.setRefundNo("RF9003");
        done.setOrderNo("WX1005");
        done.setStatus("SUCCESS");

        when(payRefundStorePort.getByRefundNo("RF9003")).thenReturn(processing, done);
        when(paymentGatewayPort.isSupported("wechat")).thenReturn(true);
        when(paymentGatewayPort.queryRefund("wechat", "WX1005", "RF9003")).thenReturn(
                GatewayRefundResult.builder()
                        .status(PayRefundStatus.SUCCESS)
                        .orderNo("WX1005")
                        .refundNo("RF9003")
                        .channelRefundId("5002")
                        .build());
        when(payRefundStorePort.markSuccessIfNotDone("RF9003", "5002")).thenReturn(true);

        PayRefundRecord result = service.syncRefundStatus("RF9003");

        assertEquals("SUCCESS", result.getStatus());
        verify(payOrderStorePort).applyRefundSuccess("WX1005", "RF9003", 1L);
    }

    @Test
    @DisplayName("失败退款单重试：复用原退款单号并收敛成功")
    void retryRefund_success() {
        PayRefundRecord failedRefund = new PayRefundRecord();
        failedRefund.setRefundNo("RF9002");
        failedRefund.setOrderNo("ALI1002");
        failedRefund.setPayType("alipay");
        failedRefund.setRefundCents(1L);
        failedRefund.setTotalCents(1L);
        failedRefund.setReason("重试测试");
        failedRefund.setStatus("FAILED");

        PayOrderRecord order = paidOrder("ALI1002", "alipay", 1L);
        when(payRefundStorePort.getByRefundNo("RF9002")).thenReturn(failedRefund);
        when(payOrderStorePort.get("ALI1002")).thenReturn(order);
        when(payRefundStorePort.markRetrying("RF9002")).thenReturn(true);
        when(payOrderStorePort.markRefunding("ALI1002", "RF9002")).thenReturn(true);
        when(paymentGatewayPort.refund(eq("alipay"), any(GatewayRefundCommand.class))).thenReturn(
                GatewayRefundResult.builder()
                        .status(PayRefundStatus.SUCCESS)
                        .orderNo("ALI1002")
                        .refundNo("RF9002")
                        .channelRefundId("20261206002")
                        .build());
        when(payRefundStorePort.markSuccessIfNotDone("RF9002", "20261206002")).thenReturn(true);

        PayRefundRecord result = service.retryRefund("RF9002");

        assertNotNull(result);
        verify(payOrderStorePort).applyRefundSuccess("ALI1002", "RF9002", 1L);
    }

    @Test
    @DisplayName("退款异步回调：订单号或退款金额与本地退款单不匹配时抛出异常拒绝收敛")
    void onRefundNotify_rejectsOrderOrAmountMismatch() {
        PayRefundRecord refund = new PayRefundRecord();
        refund.setRefundNo("RF9009");
        refund.setOrderNo("WX1009");
        refund.setRefundCents(50L);
        refund.setStatus("PROCESSING");
        when(payRefundStorePort.getByRefundNo("RF9009")).thenReturn(refund);

        assertThrows(DomainException.class,
                () -> service.onRefundNotify("RF9009", "WX_OTHER", PayRefundStatus.SUCCESS, "5009", null, 50L));
        assertThrows(DomainException.class,
                () -> service.onRefundNotify("RF9009", "WX1009", PayRefundStatus.SUCCESS, "5009", null, 100L));
        verify(payOrderStorePort, never()).applyRefundSuccess(anyString(), anyString(), anyLong());
    }

    private PayOrderRecord paidOrder(String orderNo, String payType, long amountCents) {
        PayOrderRecord record = new PayOrderRecord();
        record.setOrderNo(orderNo);
        record.setPayType(payType);
        record.setStatus("PAID");
        record.setAmountCents(amountCents);
        record.setRefundedCents(0L);
        record.setTransactionId("TX_" + orderNo);
        return record;
    }
}
