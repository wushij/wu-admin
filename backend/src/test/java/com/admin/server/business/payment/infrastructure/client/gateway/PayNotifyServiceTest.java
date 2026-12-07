package com.admin.server.business.payment.infrastructure.client.gateway;

import cn.hutool.json.JSONObject;
import com.admin.server.business.payment.application.port.PayNotifyPort;
import com.admin.server.business.payment.application.service.PayOrderAppService;
import com.admin.server.business.payment.application.service.PayRefundAppService;
import com.admin.server.shared.domain.exception.DomainException;
import com.wechat.pay.java.core.exception.ValidationException;
import com.wechat.pay.java.core.notification.NotificationConfig;
import com.wechat.pay.java.core.notification.NotificationParser;
import com.wechat.pay.java.core.notification.RequestParam;
import com.wechat.pay.java.service.payments.model.Transaction;
import com.wechat.pay.java.service.payments.model.TransactionAmount;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("PayNotifyService 回调防伪造与防重放单元测试")
class PayNotifyServiceTest {

    @Mock
    private WechatPayService wechatPayService;
    @Mock
    private AlipayService alipayService;
    @Mock
    private PayOrderAppService payOrderAppService;
    @Mock
    private PayRefundAppService payRefundAppService;
    @Mock
    private PayNotifyReplayGuard replayGuard;
    @Mock
    private NotificationParser wechatParser;

    private boolean alipaySignatureValid = true;
    private PayNotifyService notifyService;

    @BeforeEach
    void setUp() {
        notifyService = new PayNotifyService(
                wechatPayService, alipayService, payOrderAppService, payRefundAppService, replayGuard) {
            @Override
            NotificationParser createWechatParser(NotificationConfig notificationConfig) {
                return wechatParser;
            }

            @Override
            boolean verifyAlipaySignature(Map<String, String> params, String publicKey, String signType) {
                return alipaySignatureValid;
            }
        };
    }

    @Test
    @DisplayName("微信回调：缺失请求头或时间戳过期直接返回 401 且不进入解析流程")
    void wechatNotify_rejectsMissingHeadersOrExpiredTimestamp() {
        PayNotifyPort.WechatNotifyAck missing = notifyService.handleWechatNotify("", "n", "1796551200", "sig", "{}");
        assertEquals(401, missing.httpStatus());
        assertEquals("FAIL", missing.code());

        doThrow(new IllegalArgumentException("微信回调时间戳已过期或偏差过大"))
                .when(replayGuard).validateWechatTimestamp("1000000000");

        PayNotifyPort.WechatNotifyAck expired = notifyService.handleWechatNotify(
                "SERIAL_1", "NONCE_1", "1000000000", "SIG_1", "{\"id\":\"EV_1\"}");
        assertEquals(401, expired.httpStatus());
        assertEquals("FAIL", expired.code());
        verifyNoInteractions(wechatPayService, payOrderAppService);
    }

    @Test
    @DisplayName("微信回调：原包重复重放被拦截返回 401 且不重复入账")
    void wechatNotify_blocksExactReplayPacket() {
        mockValidWechatSetup();
        Transaction tx = validWechatTx("MCH_1", "WX_APP_1", "WX1001", 100);
        when(wechatParser.parse(any(RequestParam.class), eq(Transaction.class))).thenReturn(tx);
        when(replayGuard.tryAcquireWechatRequest("SERIAL_1", "1796551200", "NONCE_1"))
                .thenReturn(true, false);
        when(replayGuard.isWechatEventDone("EV_1")).thenReturn(false);

        PayNotifyPort.WechatNotifyAck first = notifyService.handleWechatNotify(
                "SERIAL_1", "NONCE_1", "1796551200", "SIG_1", "{\"id\":\"EV_1\",\"event_type\":\"TRANSACTION.SUCCESS\"}");
        PayNotifyPort.WechatNotifyAck replay = notifyService.handleWechatNotify(
                "SERIAL_1", "NONCE_1", "1796551200", "SIG_1", "{\"id\":\"EV_1\",\"event_type\":\"TRANSACTION.SUCCESS\"}");

        assertEquals(200, first.httpStatus());
        assertEquals("SUCCESS", first.code());
        assertEquals(401, replay.httpStatus());
        assertEquals("FAIL", replay.code());
        verify(payOrderAppService).onPayNotifySuccess("WX1001", "wechat", "TX_WX_1", 100L);
        verify(replayGuard).markWechatEventDone("EV_1");
    }

    @Test
    @DisplayName("微信回调：已处理成功的 eventId 在新 nonce 重试时直接幂等返回 200")
    void wechatNotify_doneEventIdShortCircuitsIdempotently() {
        mockValidWechatSetup();
        Transaction tx = validWechatTx("MCH_1", "WX_APP_1", "WX1002", 100);
        when(wechatParser.parse(any(RequestParam.class), eq(Transaction.class))).thenReturn(tx);
        when(replayGuard.tryAcquireWechatRequest("SERIAL_1", "1796551215", "NONCE_NEW")).thenReturn(true);
        when(replayGuard.isWechatEventDone("EV_DONE")).thenReturn(true);

        PayNotifyPort.WechatNotifyAck ack = notifyService.handleWechatNotify(
                "SERIAL_1", "NONCE_NEW", "1796551215", "SIG_2", "{\"id\":\"EV_DONE\",\"event_type\":\"TRANSACTION.SUCCESS\"}");

        assertEquals(200, ack.httpStatus());
        assertEquals("SUCCESS", ack.code());
        verify(payOrderAppService, never()).onPayNotifySuccess(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("微信回调：签名伪造、mchid 不匹配或金额异常均返回 401 拒绝")
    void wechatNotify_rejectsForgedSignatureOrMismatchedMerchant() {
        mockValidWechatSetup();
        when(wechatParser.parse(any(RequestParam.class), eq(Transaction.class)))
                .thenThrow(new ValidationException("bad signature"));

        PayNotifyPort.WechatNotifyAck badSig = notifyService.handleWechatNotify(
                "SERIAL_1", "NONCE_BAD", "1796551200", "SIG_BAD", "{\"id\":\"EV_BAD\"}");
        assertEquals(401, badSig.httpStatus());

        // mchid 串单伪造
        Transaction wrongMch = validWechatTx("OTHER_MCH", "WX_APP_1", "WX1003", 100);
        when(wechatParser.parse(any(RequestParam.class), eq(Transaction.class))).thenReturn(wrongMch);
        when(replayGuard.tryAcquireWechatRequest("SERIAL_1", "1796551200", "NONCE_MCH")).thenReturn(true);
        when(replayGuard.isWechatEventDone("EV_MCH")).thenReturn(false);

        PayNotifyPort.WechatNotifyAck badMch = notifyService.handleWechatNotify(
                "SERIAL_1", "NONCE_MCH", "1796551200", "SIG_OK", "{\"id\":\"EV_MCH\"}");
        assertEquals(401, badMch.httpStatus());
        verify(payOrderAppService, never()).onPayNotifySuccess(anyString(), anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("支付宝回调：app_id 不匹配、时间过期或签名无效均返回 failure")
    void alipayNotify_rejectsMismatchAppIdAndExpiredTime() {
        JSONObject config = new JSONObject();
        config.set("enabled", true);
        config.set("appId", "ALI_APP_REAL");
        config.set("publicKey", "PUB_KEY_CONTENT");
        config.set("signType", "RSA2");
        when(alipayService.getAlipayConfig()).thenReturn(config);

        Map<String, String> wrongApp = baseAlipayParams();
        wrongApp.put("app_id", "ALI_APP_FAKE");
        assertEquals("failure", notifyService.handleAlipayNotify(wrongApp));

        Map<String, String> expired = baseAlipayParams();
        doThrow(new IllegalArgumentException("expired")).when(replayGuard).validateAlipayTimestamp("2026-12-06 18:00:00");
        assertEquals("failure", notifyService.handleAlipayNotify(expired));

        doNothing().when(replayGuard).validateAlipayTimestamp("2026-12-06 18:00:00");
        alipaySignatureValid = false;
        assertEquals("failure", notifyService.handleAlipayNotify(baseAlipayParams()));
        verifyNoInteractions(payOrderAppService);
    }

    @Test
    @DisplayName("支付宝回调：合法通知幂等去重且释放并发锁，金额不匹配时拒绝写入")
    void alipayNotify_idempotentAndRejectsAmountMismatch() {
        JSONObject config = new JSONObject();
        config.set("enabled", true);
        config.set("appId", "ALI_APP_REAL");
        config.set("publicKey", "PUB_KEY_CONTENT");
        config.set("signType", "RSA2");
        when(alipayService.getAlipayConfig()).thenReturn(config);
        doNothing().when(replayGuard).validateAlipayTimestamp("2026-12-06 18:00:00");
        alipaySignatureValid = true;

        // 已处理完成的 notify_id 直接幂等返回 success
        when(replayGuard.isAlipayNotifyDone("NOTIFY_DONE")).thenReturn(true);
        Map<String, String> doneParams = baseAlipayParams();
        doneParams.put("notify_id", "NOTIFY_DONE");
        assertEquals("success", notifyService.handleAlipayNotify(doneParams));
        verify(payOrderAppService, never()).onPayNotifySuccess(anyString(), anyString(), anyString(), anyLong());

        // 业务核验抛出金额不匹配时返回 failure 且释放并发锁
        when(replayGuard.isAlipayNotifyDone("NOTIFY_NEW")).thenReturn(false);
        when(replayGuard.tryAcquireAlipayLock("NOTIFY_NEW")).thenReturn(true);
        doThrow(new DomainException(400, "支付回调金额与订单应收金额不一致"))
                .when(payOrderAppService).onPayNotifySuccess("ALI1001", "alipay", "202612060001", 1L);

        Map<String, String> badAmount = baseAlipayParams();
        badAmount.put("notify_id", "NOTIFY_NEW");
        assertEquals("failure", notifyService.handleAlipayNotify(badAmount));
        verify(replayGuard).releaseAlipayLock("NOTIFY_NEW");
        verify(replayGuard, never()).markAlipayNotifyDone("NOTIFY_NEW");
    }

    private void mockValidWechatSetup() {
        doNothing().when(replayGuard).validateWechatTimestamp(anyString());
        JSONObject config = new JSONObject();
        config.set("enabled", true);
        config.set("mchId", "MCH_1");
        config.set("appId", "WX_APP_1");
        when(wechatPayService.getWechatPayConfig()).thenReturn(config);
        when(wechatPayService.buildNotificationConfig(config)).thenReturn(mock(NotificationConfig.class));
    }

    private Transaction validWechatTx(String mchId, String appId, String orderNo, int totalCents) {
        Transaction tx = new Transaction();
        tx.setMchid(mchId);
        tx.setAppid(appId);
        tx.setOutTradeNo(orderNo);
        tx.setTransactionId("TX_WX_1");
        tx.setTradeState(Transaction.TradeStateEnum.SUCCESS);
        TransactionAmount amount = new TransactionAmount();
        amount.setTotal(totalCents);
        tx.setAmount(amount);
        return tx;
    }

    private Map<String, String> baseAlipayParams() {
        Map<String, String> params = new HashMap<>();
        params.put("app_id", "ALI_APP_REAL");
        params.put("notify_time", "2026-12-06 18:00:00");
        params.put("notify_id", "NOTIFY_1");
        params.put("out_trade_no", "ALI1001");
        params.put("trade_no", "202612060001");
        params.put("trade_status", "TRADE_SUCCESS");
        params.put("total_amount", "0.01");
        params.put("sign", "FAKE_RSA2_SIGN");
        params.put("sign_type", "RSA2");
        return params;
    }
}
