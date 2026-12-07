package com.admin.server.business.payment.infrastructure.client.gateway;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.admin.server.business.payment.application.port.PayNotifyPort;
import com.admin.server.business.payment.application.service.PayOrderAppService;
import com.admin.server.business.payment.application.service.PayRefundAppService;
import com.admin.server.business.payment.domain.model.MoneyCents;
import com.admin.server.business.payment.domain.model.PayChannelType;
import com.admin.server.business.payment.domain.model.PayRefundStatus;
import com.admin.server.shared.domain.exception.DomainException;
import com.alipay.api.AlipayApiException;
import com.alipay.api.internal.util.AlipaySignature;
import com.wechat.pay.java.core.exception.ValidationException;
import com.wechat.pay.java.core.notification.NotificationConfig;
import com.wechat.pay.java.core.notification.NotificationParser;
import com.wechat.pay.java.core.notification.RequestParam;
import com.wechat.pay.java.service.payments.model.Transaction;
import com.wechat.pay.java.service.refund.model.RefundNotification;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Map;

/**
 * 支付与退款异步回调通知适配器（微信 APIv3 / 支付宝）。
 *
 * <p>防伪造与防重放防线：
 * <ol>
 *   <li>请求头/必传参数完整性检查；</li>
 *   <li>微信 {@code Wechatpay-Timestamp}（±5 分钟）与支付宝 {@code notify_time} 时间窗口校验；</li>
 *   <li>官方公钥/证书签名验证与微信 AES-256-GCM 报文解密；</li>
 *   <li>基于 Redis 的原包重放拦截与已完成事件幂等去重；</li>
 *   <li>商户身份（mchid/appId）、订单归属与实付/退款金额一致性核验。</li>
 * </ol></p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayNotifyService implements PayNotifyPort {

    private final WechatPayService wechatPayService;
    private final AlipayService alipayService;
    private final PayOrderAppService payOrderAppService;
    private final PayRefundAppService payRefundAppService;
    private final PayNotifyReplayGuard replayGuard;

    /**
     * 处理微信支付或微信退款异步通知（同一 notify_url 依据 event_type 自动分流）。
     */
    @Override
    public WechatNotifyAck handleWechatNotify(String serial, String nonce, String timestamp,
                                              String signature, String body) {
        if (!StringUtils.hasText(serial) || !StringUtils.hasText(nonce)
                || !StringUtils.hasText(timestamp) || !StringUtils.hasText(signature)
                || !StringUtils.hasText(body)) {
            log.warn("微信回调缺少必需的验签请求头或报文体");
            return new WechatNotifyAck(401, "FAIL", "缺少微信回调验签请求头或报文");
        }

        try {
            replayGuard.validateWechatTimestamp(timestamp);
        } catch (IllegalArgumentException e) {
            log.warn("微信回调时间戳校验拒绝: timestamp={}, reason={}", timestamp, e.getMessage());
            return new WechatNotifyAck(401, "FAIL", e.getMessage());
        }

        boolean requestAcquired = false;
        try {
            JSONObject config = wechatPayService.getWechatPayConfig();
            if (config == null) {
                return new WechatNotifyAck(500, "FAIL", "微信支付配置不存在或未启用");
            }

            NotificationConfig notificationConfig = wechatPayService.buildNotificationConfig(config);
            RequestParam requestParam = new RequestParam.Builder()
                    .serialNumber(serial)
                    .nonce(nonce)
                    .signature(signature)
                    .timestamp(timestamp)
                    .body(body)
                    .build();

            NotificationParser parser = createWechatParser(notificationConfig);
            WechatMeta meta = extractWechatMeta(body);

            Transaction transaction = null;
            RefundNotification refundNotify = null;
            if (meta.eventType() != null && meta.eventType().startsWith("REFUND.")) {
                refundNotify = parser.parse(requestParam, RefundNotification.class);
            } else {
                transaction = parser.parse(requestParam, Transaction.class);
            }

            // 验签与 AES-256-GCM 解密通过后再抢占 (serial, timestamp, nonce) 原包重放锁
            requestAcquired = replayGuard.tryAcquireWechatRequest(serial, timestamp, nonce);
            if (!requestAcquired) {
                log.warn("拦截微信回调原包重放请求: serial={}, timestamp={}, nonce={}", serial, timestamp, nonce);
                return new WechatNotifyAck(401, "FAIL", "检测到重复回调请求");
            }

            // 微信合法重试会携带新 timestamp/nonce 与同一 event.id；已成功处理过的事件直接幂等应答
            if (StringUtils.hasText(meta.eventId()) && replayGuard.isWechatEventDone(meta.eventId())) {
                log.info("微信回调事件已幂等处理: eventId={}, eventType={}", meta.eventId(), meta.eventType());
                return new WechatNotifyAck(200, "SUCCESS", "成功");
            }

            if (refundNotify != null) {
                PayRefundStatus status = WechatPayService.mapRefundStatus(refundNotify.getRefundStatus());
                String failMsg = status == PayRefundStatus.ABNORMAL
                        ? "微信退款异常，请登录商户平台处理"
                        : (status == PayRefundStatus.CLOSED ? "微信退款已关闭" : null);
                Long notifyRefundCents = refundNotify.getAmount() != null ? refundNotify.getAmount().getRefund() : null;
                payRefundAppService.onRefundNotify(
                        refundNotify.getOutRefundNo(),
                        refundNotify.getOutTradeNo(),
                        status,
                        refundNotify.getRefundId(),
                        failMsg,
                        notifyRefundCents);
                log.info("微信退款回调处理完成: orderNo={}, refundNo={}, status={}",
                        refundNotify.getOutTradeNo(), refundNotify.getOutRefundNo(), status);
            } else if (transaction != null) {
                verifyWechatMerchantIdentity(config, transaction);
                if (Transaction.TradeStateEnum.SUCCESS.equals(transaction.getTradeState())) {
                    long amountCents = transaction.getAmount() != null && transaction.getAmount().getTotal() != null
                            ? transaction.getAmount().getTotal()
                            : 0L;
                    payOrderAppService.onPayNotifySuccess(
                            transaction.getOutTradeNo(),
                            PayChannelType.WECHAT.getCode(),
                            transaction.getTransactionId(),
                            amountCents);
                    log.info("微信支付回调成功: orderNo={}, transactionId={}",
                            transaction.getOutTradeNo(), transaction.getTransactionId());
                }
            }

            replayGuard.markWechatEventDone(meta.eventId());
            return new WechatNotifyAck(200, "SUCCESS", "成功");
        } catch (ValidationException e) {
            log.error("微信回调验签失败: {}", e.getMessage());
            return new WechatNotifyAck(401, "FAIL", "签名验证失败");
        } catch (DomainException e) {
            log.warn("微信回调业务核验拒绝: code={}, msg={}", e.getCode(), e.getMessage());
            return new WechatNotifyAck(401, "FAIL", e.getMessage());
        } catch (Exception e) {
            if (requestAcquired) {
                replayGuard.releaseWechatRequest(serial, timestamp, nonce);
            }
            log.error("微信回调处理失败", e);
            return new WechatNotifyAck(500, "FAIL", e.getMessage() != null ? e.getMessage() : "系统异常");
        }
    }

    @Override
    public String handleAlipayNotify(Map<String, String> params) {
        if (params == null || params.isEmpty()) {
            log.warn("支付宝回调参数为空");
            return "failure";
        }
        String notifyTime = params.get("notify_time");
        String notifyId = params.get("notify_id");
        String notifyAppId = params.get("app_id");
        String outTradeNo = params.get("out_trade_no");
        if (!StringUtils.hasText(params.get("sign")) || !StringUtils.hasText(notifyTime)
                || !StringUtils.hasText(notifyId) || !StringUtils.hasText(notifyAppId)
                || !StringUtils.hasText(outTradeNo)) {
            log.warn("支付宝回调缺少关键参数: appId={}, notifyId={}, outTradeNo={}", notifyAppId, notifyId, outTradeNo);
            return "failure";
        }

        try {
            JSONObject config = alipayService.getAlipayConfig();
            if (config == null) {
                log.error("支付宝配置不存在或未启用");
                return "failure";
            }

            String configuredAppId = config.getStr("appId", "").trim();
            if (!StringUtils.hasText(configuredAppId) || !configuredAppId.equals(notifyAppId.trim())) {
                log.warn("支付宝回调 app_id 不匹配: expected={}, actual={}", configuredAppId, notifyAppId);
                return "failure";
            }

            try {
                replayGuard.validateAlipayTimestamp(notifyTime);
            } catch (IllegalArgumentException e) {
                log.warn("支付宝回调时间窗口校验拒绝: notifyTime={}, reason={}", notifyTime, e.getMessage());
                return "failure";
            }

            String publicKey = PemKeyNormalizer.stripPemHeaders(config.getStr("publicKey", ""));
            String signType = config.getStr("signType", "RSA2");
            if (!StringUtils.hasText(publicKey)) {
                log.error("支付宝公钥未配置");
                return "failure";
            }

            if (!verifyAlipaySignature(params, publicKey, signType)) {
                log.error("支付宝回调验签失败: orderNo={}", outTradeNo);
                return "failure";
            }

            if (replayGuard.isAlipayNotifyDone(notifyId)) {
                log.info("支付宝回调已幂等处理: notifyId={}, outTradeNo={}", notifyId, outTradeNo);
                return "success";
            }

            if (!replayGuard.tryAcquireAlipayLock(notifyId)) {
                log.warn("检测到支付宝同一通知并发投递: notifyId={}, outTradeNo={}", notifyId, outTradeNo);
                return "failure";
            }

            try {
                // 支付宝退款异步通知会携带 refund_fee 或 gmt_refund 参数
                if (StringUtils.hasText(params.get("refund_fee")) || StringUtils.hasText(params.get("gmt_refund"))) {
                    String outRefundNo = StringUtils.hasText(params.get("out_biz_no"))
                            ? params.get("out_biz_no")
                            : params.get("out_request_no");
                    String tradeNo = params.get("trade_no");
                    Long refundCents = StringUtils.hasText(params.get("refund_fee"))
                            ? MoneyCents.yuanToCents(params.get("refund_fee"))
                            : null;
                    payRefundAppService.onRefundNotify(
                            outRefundNo, outTradeNo, PayRefundStatus.SUCCESS, tradeNo, null, refundCents);
                    replayGuard.markAlipayNotifyDone(notifyId);
                    log.info("支付宝退款回调处理完成: orderNo={}, refundNo={}", outTradeNo, outRefundNo);
                    return "success";
                }

                String tradeStatus = params.get("trade_status");
                if ("TRADE_SUCCESS".equals(tradeStatus) || "TRADE_FINISHED".equals(tradeStatus)) {
                    long amountCents = StringUtils.hasText(params.get("total_amount"))
                            ? MoneyCents.yuanToCents(params.get("total_amount"))
                            : 0L;
                    payOrderAppService.onPayNotifySuccess(
                            outTradeNo,
                            PayChannelType.ALIPAY.getCode(),
                            params.get("trade_no"),
                            amountCents);
                    log.info("支付宝支付回调成功: orderNo={}", outTradeNo);
                }
                replayGuard.markAlipayNotifyDone(notifyId);
                return "success";
            } finally {
                replayGuard.releaseAlipayLock(notifyId);
            }
        } catch (DomainException e) {
            log.warn("支付宝回调业务核验拒绝: outTradeNo={}, msg={}", outTradeNo, e.getMessage());
            return "failure";
        } catch (Exception e) {
            log.error("支付宝回调处理失败", e);
            return "failure";
        }
    }

    NotificationParser createWechatParser(NotificationConfig notificationConfig) {
        return new NotificationParser(notificationConfig);
    }

    boolean verifyAlipaySignature(Map<String, String> params, String publicKey, String signType)
            throws AlipayApiException {
        return AlipaySignature.rsaCheckV1(params, publicKey, "UTF-8", signType);
    }

    private void verifyWechatMerchantIdentity(JSONObject config, Transaction transaction) {
        String configuredMchId = config.getStr("mchId", "").trim();
        String configuredAppId = config.getStr("appId", "").trim();
        if (StringUtils.hasText(transaction.getMchid()) && !configuredMchId.equals(transaction.getMchid().trim())) {
            throw new DomainException(401, "微信支付回调商户号与系统配置不匹配");
        }
        if (StringUtils.hasText(transaction.getAppid()) && !configuredAppId.equals(transaction.getAppid().trim())) {
            throw new DomainException(401, "微信支付回调应用 AppID 与系统配置不匹配");
        }
    }

    private WechatMeta extractWechatMeta(String body) {
        if (!StringUtils.hasText(body)) {
            return new WechatMeta(null, null);
        }
        try {
            JSONObject obj = JSONUtil.parseObj(body);
            return new WechatMeta(obj.getStr("id"), obj.getStr("event_type"));
        } catch (Exception e) {
            return new WechatMeta(null, null);
        }
    }

    private record WechatMeta(String eventId, String eventType) {
    }
}
