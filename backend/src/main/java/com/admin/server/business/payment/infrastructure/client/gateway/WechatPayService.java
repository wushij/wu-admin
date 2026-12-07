package com.admin.server.business.payment.infrastructure.client.gateway;

import cn.hutool.core.util.IdUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.hutool.json.JSONObject;
import com.admin.server.business.payment.application.dto.GatewayPayQueryResult;
import com.admin.server.business.payment.application.dto.GatewayRefundCommand;
import com.admin.server.business.payment.application.dto.GatewayRefundResult;
import com.admin.server.business.payment.application.port.PaymentConfigPort;
import com.admin.server.business.payment.domain.model.PayChannelType;
import com.admin.server.business.payment.domain.model.PayRefundStatus;
import com.admin.server.shared.domain.exception.DomainException;
import com.wechat.pay.java.core.Config;
import com.wechat.pay.java.core.RSAAutoCertificateConfig;
import com.wechat.pay.java.core.RSAPublicKeyConfig;
import com.wechat.pay.java.core.exception.HttpException;
import com.wechat.pay.java.core.exception.ServiceException;
import com.wechat.pay.java.core.http.DefaultHttpClientBuilder;
import com.wechat.pay.java.core.http.HttpClient;
import com.wechat.pay.java.core.notification.NotificationConfig;
import com.wechat.pay.java.service.payments.model.Transaction;
import com.wechat.pay.java.service.payments.nativepay.NativePayService;
import com.wechat.pay.java.service.payments.nativepay.model.Amount;
import com.wechat.pay.java.service.payments.nativepay.model.PrepayRequest;
import com.wechat.pay.java.service.payments.nativepay.model.PrepayResponse;
import com.wechat.pay.java.service.payments.nativepay.model.QueryOrderByOutTradeNoRequest;
import com.wechat.pay.java.service.refund.RefundService;
import com.wechat.pay.java.service.refund.model.AmountReq;
import com.wechat.pay.java.service.refund.model.CreateRequest;
import com.wechat.pay.java.service.refund.model.QueryByOutRefundNoRequest;
import com.wechat.pay.java.service.refund.model.Refund;
import com.wechat.pay.java.service.refund.model.Status;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.Map;

/**
 * 微信支付 APIv3 网关适配：
 * <ul>
 *   <li>同时支持平台证书自动更新模式（RSAAutoCertificateConfig）与微信支付公钥模式（RSAPublicKeyConfig）；</li>
 *   <li>显式配置 HTTP 连接/读写超时；</li>
 *   <li>支持 Native 下单、主动查单、原路退款与退款进度查询。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WechatPayService extends AbstractPayService {

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 10000;
    private static final int WRITE_TIMEOUT_MS = 10000;

    private final PaymentConfigPort configHelper;
    private volatile CachedWechatClient cachedClient;

    @Override
    public Map<String, String> createTestOrder() {
        Map<String, String> result = new HashMap<>();
        String orderNo = "WX" + IdUtil.getSnowflakeNextIdStr();
        result.put("orderNo", orderNo);

        JSONObject config = requireEnabledConfig();
        String appId = config.getStr("appId", "");
        String mchId = config.getStr("mchId", "");
        String notifyUrl = config.getStr("notifyUrl", "");

        try {
            NativePayService service = buildNativePayService(config);

            PrepayRequest request = new PrepayRequest();
            request.setAppid(appId);
            request.setMchid(mchId);
            request.setDescription("支付测试订单");
            request.setOutTradeNo(orderNo);
            if (StringUtils.hasText(notifyUrl)) {
                request.setNotifyUrl(notifyUrl.trim());
            }

            Amount amount = new Amount();
            amount.setTotal(1);
            amount.setCurrency("CNY");
            request.setAmount(amount);

            PrepayResponse response = service.prepay(request);
            String codeUrl = response.getCodeUrl();
            result.put("qrcode", generateQRCode(codeUrl));
            result.put("payUrl", codeUrl);
            log.info("微信支付测试订单创建成功: orderNo={}", orderNo);
        } catch (DomainException e) {
            throw e;
        } catch (Exception e) {
            log.error("创建微信支付测试订单失败", e);
            throw new DomainException(500, "创建微信支付测试订单失败: " + extractWechatError(e));
        }
        return result;
    }

    @Override
    public GatewayPayQueryResult queryOrder(String orderNo) {
        JSONObject config = getWechatPayConfig();
        if (config == null) {
            return null;
        }
        try {
            NativePayService service = buildNativePayService(config);
            QueryOrderByOutTradeNoRequest request = new QueryOrderByOutTradeNoRequest();
            request.setMchid(config.getStr("mchId", ""));
            request.setOutTradeNo(orderNo);

            Transaction transaction = service.queryOrderByOutTradeNo(request);
            log.info("微信查单: orderNo={}, state={}", orderNo, transaction.getTradeState());

            boolean paid = Transaction.TradeStateEnum.SUCCESS.equals(transaction.getTradeState());
            long amountCents = transaction.getAmount() != null && transaction.getAmount().getTotal() != null
                    ? transaction.getAmount().getTotal()
                    : 0L;
            return GatewayPayQueryResult.builder()
                    .paid(paid)
                    .orderNo(orderNo)
                    .payType(PayChannelType.WECHAT.getCode())
                    .transactionId(transaction.getTransactionId())
                    .amountCents(amountCents)
                    .channelStatus(transaction.getTradeState() != null ? transaction.getTradeState().name() : null)
                    .build();
        } catch (Exception e) {
            log.warn("微信查单失败 orderNo={}: {}", orderNo, extractWechatError(e));
            return null;
        }
    }

    @Override
    public GatewayRefundResult refund(GatewayRefundCommand command) {
        JSONObject config = requireEnabledConfig();
        try {
            RefundService refundService = buildRefundService(config);
            CreateRequest request = new CreateRequest();
            request.setOutTradeNo(command.getOrderNo());
            request.setOutRefundNo(command.getRefundNo());
            if (StringUtils.hasText(command.getReason())) {
                request.setReason(command.getReason());
            }
            String notifyUrl = config.getStr("notifyUrl", "");
            if (isValidHttpsNotifyUrl(notifyUrl)) {
                request.setNotifyUrl(notifyUrl.trim());
            }

            AmountReq amount = new AmountReq();
            amount.setRefund(command.getRefundCents());
            amount.setTotal(command.getTotalCents());
            amount.setCurrency("CNY");
            request.setAmount(amount);

            Refund refund = refundService.create(request);
            log.info("微信退款请求完成: orderNo={}, refundNo={}, status={}, refundId={}",
                    command.getOrderNo(), command.getRefundNo(), refund.getStatus(), refund.getRefundId());
            return toRefundResult(refund, command.getOrderNo(), command.getRefundNo());
        } catch (HttpException e) {
            // 网络层异常（连接失败、超时、TLS 等）无法确认网关是否受理，保持处理中等待查单收敛
            log.warn("微信退款网络异常且结果未知 orderNo={}, refundNo={}: {}",
                    command.getOrderNo(), command.getRefundNo(), e.getMessage());
            return GatewayRefundResult.builder()
                    .status(PayRefundStatus.PROCESSING)
                    .orderNo(command.getOrderNo())
                    .refundNo(command.getRefundNo())
                    .message("微信退款请求结果未知，已保留处理中，请稍后同步进度")
                    .build();
        } catch (ServiceException e) {
            if (isGatewayRejected(e.getHttpStatusCode())) {
                // 4xx（排除 408/429）表示网关明确拒绝，请求未被受理，可安全判定失败
                String msg = extractWechatError(e);
                log.warn("微信退款被网关拒绝 orderNo={}, refundNo={}, statusCode={}: {}",
                        command.getOrderNo(), command.getRefundNo(), e.getHttpStatusCode(), msg);
                return GatewayRefundResult.builder()
                        .status(PayRefundStatus.FAILED)
                        .orderNo(command.getOrderNo())
                        .refundNo(command.getRefundNo())
                        .message("微信退款失败: " + msg)
                        .build();
            }
            // 5xx / 408 / 429：服务端暂时不可用或限流，无法确认受理结果
            log.warn("微信退款结果未知 orderNo={}, refundNo={}, statusCode={}: {}",
                    command.getOrderNo(), command.getRefundNo(), e.getHttpStatusCode(), e.getErrorMessage());
            return GatewayRefundResult.builder()
                    .status(PayRefundStatus.PROCESSING)
                    .orderNo(command.getOrderNo())
                    .refundNo(command.getRefundNo())
                    .message("微信退款请求结果未知，已保留处理中，请稍后同步进度")
                    .build();
        } catch (Exception e) {
            if (e instanceof DomainException) {
                // 配置缺失或参数非法，请求未发出，属于明确失败
                log.warn("微信退款前置校验失败 orderNo={}, refundNo={}: {}",
                        command.getOrderNo(), command.getRefundNo(), e.getMessage());
                return GatewayRefundResult.builder()
                        .status(PayRefundStatus.FAILED)
                        .orderNo(command.getOrderNo())
                        .refundNo(command.getRefundNo())
                        .message("微信退款失败: " + e.getMessage())
                        .build();
            }
            // 其余异常无法判断网关是否已受理，保留处理中，避免误判失败后重复发起退款
            log.error("微信退款调用异常且结果未知 orderNo={}, refundNo={}",
                    command.getOrderNo(), command.getRefundNo(), e);
            return GatewayRefundResult.builder()
                    .status(PayRefundStatus.PROCESSING)
                    .orderNo(command.getOrderNo())
                    .refundNo(command.getRefundNo())
                    .message("微信退款请求结果未知，已保留处理中，请稍后同步进度")
                    .build();
        }
    }

    @Override
    public GatewayRefundResult queryRefund(String orderNo, String refundNo) {
        JSONObject config = getWechatPayConfig();
        if (config == null) {
            return null;
        }
        try {
            RefundService refundService = buildRefundService(config);
            QueryByOutRefundNoRequest request = new QueryByOutRefundNoRequest();
            request.setOutRefundNo(refundNo);
            Refund refund = refundService.queryByOutRefundNo(request);
            log.info("微信查询退款: refundNo={}, status={}", refundNo, refund.getStatus());
            return toRefundResult(refund, orderNo, refundNo);
        } catch (Exception e) {
            log.warn("微信查询退款失败 refundNo={}: {}", refundNo, extractWechatError(e));
            return null;
        }
    }

    /**
     * 构建可用于微信异步通知验签解密的配置（同时兼容公钥模式与平台证书模式，按配置指纹缓存复用）。
     */
    NotificationConfig buildNotificationConfig(JSONObject config) {
        Config sdkConfig = getOrBuildCachedClient(config).sdkConfig();
        if (sdkConfig instanceof NotificationConfig notificationConfig) {
            return notificationConfig;
        }
        throw new DomainException(500, "微信支付配置未实现 NotificationConfig");
    }

    JSONObject getWechatPayConfig() {
        JSONObject payment = configHelper.getGroupJson(PaymentConfigPort.GROUP_PAYMENT);
        if (payment == null || !payment.containsKey("wechatPay")) {
            return null;
        }
        JSONObject config = payment.getJSONObject("wechatPay");
        if (config == null || !config.getBool("enabled", false)) {
            return null;
        }
        return config;
    }

    private JSONObject requireEnabledConfig() {
        JSONObject config = getWechatPayConfig();
        if (config == null) {
            throw new DomainException(400, "微信支付未启用或配置不存在");
        }
        String mchId = config.getStr("mchId", "");
        String appId = config.getStr("appId", "");
        String apiV3Key = config.getStr("apiV3Key", "");
        String privateKey = config.getStr("privateKey", "");
        String certSerialNo = config.getStr("certSerialNo", "");
        if (!StringUtils.hasText(mchId) || !StringUtils.hasText(appId)
                || !StringUtils.hasText(apiV3Key) || !StringUtils.hasText(privateKey)
                || !StringUtils.hasText(certSerialNo)) {
            throw new DomainException(400, "微信支付配置不完整，请检查商户号、AppID、APIv3密钥、证书序列号及商户私钥");
        }
        return config;
    }

    private NativePayService buildNativePayService(JSONObject config) {
        HttpClient httpClient = getOrBuildCachedClient(config).httpClient();
        return new NativePayService.Builder().httpClient(httpClient).build();
    }

    private RefundService buildRefundService(JSONObject config) {
        HttpClient httpClient = getOrBuildCachedClient(config).httpClient();
        return new RefundService.Builder().httpClient(httpClient).build();
    }

    private CachedWechatClient getOrBuildCachedClient(JSONObject config) {
        String fingerprint = buildConfigFingerprint(config);
        CachedWechatClient current = this.cachedClient;
        if (current != null && current.fingerprint().equals(fingerprint)) {
            return current;
        }
        synchronized (this) {
            current = this.cachedClient;
            if (current != null && current.fingerprint().equals(fingerprint)) {
                return current;
            }
            Config sdkConfig = buildSdkConfig(config);
            HttpClient httpClient = new DefaultHttpClientBuilder()
                    .config(sdkConfig)
                    .connectTimeoutMs(CONNECT_TIMEOUT_MS)
                    .readTimeoutMs(READ_TIMEOUT_MS)
                    .writeTimeoutMs(WRITE_TIMEOUT_MS)
                    .build();
            CachedWechatClient rebuilt = new CachedWechatClient(fingerprint, sdkConfig, httpClient);
            this.cachedClient = rebuilt;
            return rebuilt;
        }
    }

    private String buildConfigFingerprint(JSONObject config) {
        String raw = String.join("|",
                config.getStr("mchId", "").trim(),
                config.getStr("appId", "").trim(),
                config.getStr("apiV3Key", "").trim(),
                config.getStr("certSerialNo", "").trim(),
                config.getStr("publicKeyId", "").trim(),
                config.getStr("privateKey", "").trim(),
                config.getStr("publicKey", "").trim());
        return DigestUtil.sha256Hex(raw);
    }

    private record CachedWechatClient(String fingerprint, Config sdkConfig, HttpClient httpClient) {
    }

    private Config buildSdkConfig(JSONObject config) {
        String mchId = config.getStr("mchId", "").trim();
        String apiV3Key = config.getStr("apiV3Key", "").trim();
        String privateKey = PemKeyNormalizer.ensurePem(config.getStr("privateKey", ""), "PRIVATE KEY");
        String certSerialNo = config.getStr("certSerialNo", "").trim();
        String publicKeyId = config.getStr("publicKeyId", "").trim();
        String publicKey = PemKeyNormalizer.ensurePem(config.getStr("publicKey", ""), "PUBLIC KEY");

        if (StringUtils.hasText(publicKeyId) && StringUtils.hasText(publicKey)) {
            return new RSAPublicKeyConfig.Builder()
                    .merchantId(mchId)
                    .privateKey(privateKey)
                    .merchantSerialNumber(certSerialNo)
                    .publicKey(publicKey)
                    .publicKeyId(publicKeyId)
                    .apiV3Key(apiV3Key)
                    .build();
        }
        return new RSAAutoCertificateConfig.Builder()
                .merchantId(mchId)
                .privateKey(privateKey)
                .merchantSerialNumber(certSerialNo)
                .apiV3Key(apiV3Key)
                .build();
    }

    private GatewayRefundResult toRefundResult(Refund refund, String fallbackOrderNo, String fallbackRefundNo) {
        if (refund == null) {
            return GatewayRefundResult.builder()
                    .status(PayRefundStatus.FAILED)
                    .orderNo(fallbackOrderNo)
                    .refundNo(fallbackRefundNo)
                    .message("微信退款未返回响应结果")
                    .build();
        }
        PayRefundStatus status = mapRefundStatus(refund.getStatus());
        Long refundCents = refund.getAmount() != null ? refund.getAmount().getRefund() : null;
        String message = status == PayRefundStatus.ABNORMAL
                ? "退款异常，请前往微信商户平台处理"
                : (status == PayRefundStatus.CLOSED ? "微信退款已关闭" : null);
        return GatewayRefundResult.builder()
                .status(status)
                .orderNo(StringUtils.hasText(refund.getOutTradeNo()) ? refund.getOutTradeNo() : fallbackOrderNo)
                .refundNo(StringUtils.hasText(refund.getOutRefundNo()) ? refund.getOutRefundNo() : fallbackRefundNo)
                .channelRefundId(refund.getRefundId())
                .refundCents(refundCents)
                .message(message)
                .build();
    }

    static PayRefundStatus mapRefundStatus(Status status) {
        if (status == null) {
            return PayRefundStatus.PROCESSING;
        }
        return switch (status) {
            case SUCCESS -> PayRefundStatus.SUCCESS;
            case PROCESSING -> PayRefundStatus.PROCESSING;
            case CLOSED -> PayRefundStatus.CLOSED;
            case ABNORMAL -> PayRefundStatus.ABNORMAL;
        };
    }

    private boolean isValidHttpsNotifyUrl(String notifyUrl) {
        if (!StringUtils.hasText(notifyUrl)) {
            return false;
        }
        String lower = notifyUrl.trim().toLowerCase();
        return lower.startsWith("https://");
    }

    /**
     * 只有 4xx（排除可重试的 408/429）才代表网关明确拒绝、请求未被受理。
     */
    private boolean isGatewayRejected(int statusCode) {
        return statusCode >= 400 && statusCode < 500 && statusCode != 408 && statusCode != 429;
    }

    private String extractWechatError(Exception e) {
        if (e instanceof ServiceException se) {
            return StringUtils.hasText(se.getErrorMessage()) ? se.getErrorMessage() : se.getResponseBody();
        }
        return e.getMessage();
    }

    @Override
    public String getPayType() {
        return PayChannelType.WECHAT.getCode();
    }

    @Override
    public String getPayTypeName() {
        return PayChannelType.WECHAT.getLabel();
    }
}
