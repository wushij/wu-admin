package com.admin.server.business.payment.infrastructure.client.gateway;

import cn.hutool.core.util.IdUtil;
import cn.hutool.crypto.digest.DigestUtil;
import cn.hutool.json.JSONObject;
import com.admin.server.business.payment.application.dto.GatewayPayQueryResult;
import com.admin.server.business.payment.application.dto.GatewayRefundCommand;
import com.admin.server.business.payment.application.dto.GatewayRefundResult;
import com.admin.server.business.payment.application.port.PaymentConfigPort;
import com.admin.server.business.payment.domain.model.MoneyCents;
import com.admin.server.business.payment.domain.model.PayChannelType;
import com.admin.server.business.payment.domain.model.PayRefundStatus;
import com.admin.server.shared.domain.exception.DomainException;
import com.alipay.api.AlipayApiException;
import com.alipay.api.AlipayClient;
import com.alipay.api.AlipayConfig;
import com.alipay.api.DefaultAlipayClient;
import com.alipay.api.domain.AlipayTradeFastpayRefundQueryModel;
import com.alipay.api.domain.AlipayTradePrecreateModel;
import com.alipay.api.domain.AlipayTradeQueryModel;
import com.alipay.api.domain.AlipayTradeRefundModel;
import com.alipay.api.request.AlipayTradeFastpayRefundQueryRequest;
import com.alipay.api.request.AlipayTradePrecreateRequest;
import com.alipay.api.request.AlipayTradeQueryRequest;
import com.alipay.api.request.AlipayTradeRefundRequest;
import com.alipay.api.response.AlipayTradeFastpayRefundQueryResponse;
import com.alipay.api.response.AlipayTradePrecreateResponse;
import com.alipay.api.response.AlipayTradeQueryResponse;
import com.alipay.api.response.AlipayTradeRefundResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.SocketTimeoutException;
import java.util.HashMap;
import java.util.Map;

/**
 * 支付宝开放平台网关适配：
 * <ul>
 *   <li>使用 {@link AlipayConfig} 显式配置连接/读取超时；</li>
 *   <li>支持当面付预下单、主动查单、原路退款（{@code alipay.trade.refund}）及退款进度查询；</li>
 *   <li>兼容带 PEM 头尾和裸 Base64 的公钥/私钥文本。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlipayService extends AbstractPayService {

    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 10000;

    private final PaymentConfigPort configHelper;
    private volatile CachedAlipayClient cachedClient;

    @Override
    public Map<String, String> createTestOrder() {
        Map<String, String> result = new HashMap<>();
        String orderNo = "ALI" + IdUtil.getSnowflakeNextIdStr();
        result.put("orderNo", orderNo);

        JSONObject config = requireEnabledConfig();
        String notifyUrl = config.getStr("notifyUrl", "");

        try {
            AlipayClient alipayClient = buildAlipayClient(config);

            AlipayTradePrecreateModel model = new AlipayTradePrecreateModel();
            model.setOutTradeNo(orderNo);
            model.setTotalAmount("0.01");
            model.setSubject("支付测试订单");

            AlipayTradePrecreateRequest request = new AlipayTradePrecreateRequest();
            if (StringUtils.hasText(notifyUrl)) {
                request.setNotifyUrl(notifyUrl.trim());
            }
            request.setBizModel(model);

            AlipayTradePrecreateResponse response = alipayClient.execute(request);
            if (response.isSuccess()) {
                String qrCode = response.getQrCode();
                result.put("qrcode", generateQRCode(qrCode));
                result.put("payUrl", qrCode);
                log.info("支付宝测试订单创建成功: orderNo={}", orderNo);
            } else {
                throw new DomainException(500, "支付宝下单失败: " + pickAlipayError(response.getSubMsg(), response.getMsg()));
            }
        } catch (DomainException e) {
            throw e;
        } catch (AlipayApiException e) {
            log.error("创建支付宝测试订单失败", e);
            throw new DomainException(500, "创建支付宝测试订单失败: " + e.getErrMsg());
        }
        return result;
    }

    @Override
    public GatewayPayQueryResult queryOrder(String orderNo) {
        JSONObject config = getAlipayConfig();
        if (config == null) {
            return null;
        }
        try {
            AlipayClient alipayClient = buildAlipayClient(config);
            AlipayTradeQueryModel model = new AlipayTradeQueryModel();
            model.setOutTradeNo(orderNo);

            AlipayTradeQueryRequest request = new AlipayTradeQueryRequest();
            request.setBizModel(model);

            AlipayTradeQueryResponse response = alipayClient.execute(request);
            if (!response.isSuccess()) {
                log.warn("支付宝查单失败 orderNo={}: {}", orderNo, pickAlipayError(response.getSubMsg(), response.getMsg()));
                return null;
            }

            String tradeStatus = response.getTradeStatus();
            log.info("支付宝查单: orderNo={}, status={}", orderNo, tradeStatus);
            boolean paid = "TRADE_SUCCESS".equals(tradeStatus) || "TRADE_FINISHED".equals(tradeStatus);
            long amountCents = StringUtils.hasText(response.getTotalAmount())
                    ? MoneyCents.yuanToCents(response.getTotalAmount())
                    : 0L;
            return GatewayPayQueryResult.builder()
                    .paid(paid)
                    .orderNo(orderNo)
                    .payType(PayChannelType.ALIPAY.getCode())
                    .transactionId(response.getTradeNo())
                    .amountCents(amountCents)
                    .channelStatus(tradeStatus)
                    .build();
        } catch (Exception e) {
            log.warn("支付宝查单异常 orderNo={}: {}", orderNo, e.getMessage());
            return null;
        }
    }

    @Override
    public GatewayRefundResult refund(GatewayRefundCommand command) {
        JSONObject config = requireEnabledConfig();
        try {
            AlipayClient alipayClient = buildAlipayClient(config);

            AlipayTradeRefundModel model = new AlipayTradeRefundModel();
            model.setOutTradeNo(command.getOrderNo());
            if (StringUtils.hasText(command.getTransactionId())) {
                model.setTradeNo(command.getTransactionId());
            }
            model.setOutRequestNo(command.getRefundNo());
            model.setRefundAmount(MoneyCents.centsToYuan(command.getRefundCents()));
            if (StringUtils.hasText(command.getReason())) {
                model.setRefundReason(command.getReason());
            }

            AlipayTradeRefundRequest request = new AlipayTradeRefundRequest();
            request.setBizModel(model);

            AlipayTradeRefundResponse response = alipayClient.execute(request);
            if (!response.isSuccess()) {
                String msg = pickAlipayError(response.getSubMsg(), response.getMsg());
                log.warn("支付宝退款失败 orderNo={}, refundNo={}: {}", command.getOrderNo(), command.getRefundNo(), msg);
                return GatewayRefundResult.builder()
                        .status(PayRefundStatus.FAILED)
                        .orderNo(command.getOrderNo())
                        .refundNo(command.getRefundNo())
                        .message("支付宝退款失败: " + msg)
                        .build();
            }

            // 支付宝同步接口 fund_change == "Y" 表示资金立即退回；若非 "Y"（常见于幂等重复请求），主动查单核实状态
            if ("Y".equalsIgnoreCase(response.getFundChange())) {
                log.info("支付宝退款成功: orderNo={}, refundNo={}, tradeNo={}",
                        command.getOrderNo(), command.getRefundNo(), response.getTradeNo());
                return GatewayRefundResult.builder()
                        .status(PayRefundStatus.SUCCESS)
                        .orderNo(command.getOrderNo())
                        .refundNo(command.getRefundNo())
                        .channelRefundId(response.getTradeNo())
                        .refundCents(command.getRefundCents())
                        .build();
            }

            GatewayRefundResult queried = queryRefund(command.getOrderNo(), command.getRefundNo());
            if (queried != null && queried.getStatus() == PayRefundStatus.SUCCESS) {
                return queried;
            }
            return GatewayRefundResult.builder()
                    .status(PayRefundStatus.PROCESSING)
                    .orderNo(command.getOrderNo())
                    .refundNo(command.getRefundNo())
                    .channelRefundId(response.getTradeNo())
                    .refundCents(command.getRefundCents())
                    .build();
        } catch (AlipayApiException e) {
            if (isTimeoutCause(e)) {
                log.warn("支付宝退款网关超时 orderNo={}, refundNo={}: {}",
                        command.getOrderNo(), command.getRefundNo(), e.getErrMsg());
                return GatewayRefundResult.builder()
                        .status(PayRefundStatus.PROCESSING)
                        .orderNo(command.getOrderNo())
                        .refundNo(command.getRefundNo())
                        .message("支付宝退款网关响应超时，已保留处理中，请稍后同步进度")
                        .build();
            }
            if (isGatewayRejected(e)) {
                // 4xxxx 业务错误码代表支付宝明确拒绝，请求未被受理
                log.warn("支付宝退款被拒绝 orderNo={}, refundNo={}, errCode={}: {}",
                        command.getOrderNo(), command.getRefundNo(), e.getErrCode(), e.getErrMsg());
                return GatewayRefundResult.builder()
                        .status(PayRefundStatus.FAILED)
                        .orderNo(command.getOrderNo())
                        .refundNo(command.getRefundNo())
                        .message("支付宝退款失败: " + (StringUtils.hasText(e.getErrMsg()) ? e.getErrMsg() : e.getMessage()))
                        .build();
            }
            // 服务不可用、网络中断等无法确认受理结果，保留处理中等待查单收敛
            log.warn("支付宝退款结果未知 orderNo={}, refundNo={}, errCode={}: {}",
                    command.getOrderNo(), command.getRefundNo(), e.getErrCode(), e.getErrMsg());
            return GatewayRefundResult.builder()
                    .status(PayRefundStatus.PROCESSING)
                    .orderNo(command.getOrderNo())
                    .refundNo(command.getRefundNo())
                    .message("支付宝退款请求结果未知，已保留处理中，请稍后同步进度")
                    .build();
        }
    }

    @Override
    public GatewayRefundResult queryRefund(String orderNo, String refundNo) {
        JSONObject config = getAlipayConfig();
        if (config == null) {
            return null;
        }
        try {
            AlipayClient alipayClient = buildAlipayClient(config);

            AlipayTradeFastpayRefundQueryModel model = new AlipayTradeFastpayRefundQueryModel();
            model.setOutTradeNo(orderNo);
            model.setOutRequestNo(refundNo);

            AlipayTradeFastpayRefundQueryRequest request = new AlipayTradeFastpayRefundQueryRequest();
            request.setBizModel(model);

            AlipayTradeFastpayRefundQueryResponse response = alipayClient.execute(request);
            if (!response.isSuccess()) {
                log.warn("支付宝退款查询失败 orderNo={}, refundNo={}: {}",
                        orderNo, refundNo, pickAlipayError(response.getSubMsg(), response.getMsg()));
                return null;
            }
            String refundStatus = response.getRefundStatus();
            log.info("支付宝退款查询: orderNo={}, refundNo={}, status={}", orderNo, refundNo, refundStatus);
            if ("REFUND_SUCCESS".equalsIgnoreCase(refundStatus)) {
                return GatewayRefundResult.builder()
                        .status(PayRefundStatus.SUCCESS)
                        .orderNo(orderNo)
                        .refundNo(refundNo)
                        .channelRefundId(response.getTradeNo())
                        .build();
            }
            if ("REFUND_FAIL".equalsIgnoreCase(refundStatus)) {
                return GatewayRefundResult.builder()
                        .status(PayRefundStatus.FAILED)
                        .orderNo(orderNo)
                        .refundNo(refundNo)
                        .channelRefundId(response.getTradeNo())
                        .message("支付宝退款处理失败")
                        .build();
            }
            // 未传 refundStatus 且存在 refundAmount 时也视为退款成功（部分沙箱/旧接口行为）
            if (!StringUtils.hasText(refundStatus) && StringUtils.hasText(response.getRefundAmount())) {
                return GatewayRefundResult.builder()
                        .status(PayRefundStatus.SUCCESS)
                        .orderNo(orderNo)
                        .refundNo(refundNo)
                        .channelRefundId(response.getTradeNo())
                        .build();
            }
            return GatewayRefundResult.builder()
                    .status(PayRefundStatus.PROCESSING)
                    .orderNo(orderNo)
                    .refundNo(refundNo)
                    .channelRefundId(response.getTradeNo())
                    .build();
        } catch (Exception e) {
            log.warn("支付宝退款查询异常 orderNo={}, refundNo={}: {}", orderNo, refundNo, e.getMessage());
            return null;
        }
    }

    private AlipayClient buildAlipayClient(JSONObject config) throws AlipayApiException {
        String fingerprint = buildConfigFingerprint(config);
        CachedAlipayClient current = this.cachedClient;
        if (current != null && current.fingerprint().equals(fingerprint)) {
            return current.client();
        }
        synchronized (this) {
            current = this.cachedClient;
            if (current != null && current.fingerprint().equals(fingerprint)) {
                return current.client();
            }
            AlipayConfig alipayConfig = new AlipayConfig();
            alipayConfig.setServerUrl(config.getStr("gatewayUrl", "https://openapi.alipay.com/gateway.do").trim());
            alipayConfig.setAppId(config.getStr("appId", "").trim());
            alipayConfig.setPrivateKey(PemKeyNormalizer.stripPemHeaders(config.getStr("privateKey", "")));
            alipayConfig.setAlipayPublicKey(PemKeyNormalizer.stripPemHeaders(config.getStr("publicKey", "")));
            alipayConfig.setSignType(config.getStr("signType", "RSA2").trim());
            alipayConfig.setFormat("json");
            alipayConfig.setCharset("UTF-8");
            alipayConfig.setConnectTimeout(CONNECT_TIMEOUT_MS);
            alipayConfig.setReadTimeout(READ_TIMEOUT_MS);
            AlipayClient client = new DefaultAlipayClient(alipayConfig);
            this.cachedClient = new CachedAlipayClient(fingerprint, client);
            return client;
        }
    }

    private String buildConfigFingerprint(JSONObject config) {
        String raw = String.join("|",
                config.getStr("gatewayUrl", "https://openapi.alipay.com/gateway.do").trim(),
                config.getStr("appId", "").trim(),
                config.getStr("signType", "RSA2").trim(),
                config.getStr("privateKey", "").trim(),
                config.getStr("publicKey", "").trim());
        return DigestUtil.sha256Hex(raw);
    }

    private record CachedAlipayClient(String fingerprint, AlipayClient client) {
    }

    JSONObject getAlipayConfig() {
        JSONObject payment = configHelper.getGroupJson(PaymentConfigPort.GROUP_PAYMENT);
        if (payment == null || !payment.containsKey("alipay")) {
            return null;
        }
        JSONObject config = payment.getJSONObject("alipay");
        if (config == null || !config.getBool("enabled", false)) {
            return null;
        }
        return config;
    }

    private JSONObject requireEnabledConfig() {
        JSONObject config = getAlipayConfig();
        if (config == null) {
            throw new DomainException(400, "支付宝支付未启用或配置不存在");
        }
        String appId = config.getStr("appId", "");
        String privateKey = config.getStr("privateKey", "");
        String publicKey = config.getStr("publicKey", "");
        if (!StringUtils.hasText(appId) || !StringUtils.hasText(privateKey) || !StringUtils.hasText(publicKey)) {
            throw new DomainException(400, "支付宝配置不完整，请检查 AppID、应用私钥、支付宝公钥");
        }
        return config;
    }

    /**
     * 支付宝 4xxxx 业务错误码（参数错误、权限不足、业务处理失败）代表网关明确拒绝、请求未被受理；
     * 2xxxx 服务不可用与 errCode 为空的网络异常属于结果未知。
     */
    private boolean isGatewayRejected(AlipayApiException e) {
        String errCode = e.getErrCode();
        return StringUtils.hasText(errCode) && errCode.startsWith("4");
    }

    private boolean isTimeoutCause(Throwable throwable) {
        Throwable cursor = throwable;
        while (cursor != null) {
            if (cursor instanceof SocketTimeoutException) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private String pickAlipayError(String subMsg, String msg) {
        if (StringUtils.hasText(subMsg)) {
            return subMsg;
        }
        return StringUtils.hasText(msg) ? msg : "未知错误";
    }

    @Override
    public String getPayType() {
        return PayChannelType.ALIPAY.getCode();
    }

    @Override
    public String getPayTypeName() {
        return PayChannelType.ALIPAY.getLabel();
    }
}
