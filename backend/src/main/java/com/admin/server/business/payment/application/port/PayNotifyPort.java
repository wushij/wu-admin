package com.admin.server.business.payment.application.port;

import java.util.Map;

/**
 * 支付与退款异步通知处理契约（隔离底层微信/支付宝验签解密实现）。
 */
public interface PayNotifyPort {

    record WechatNotifyAck(int httpStatus, String code, String message) {
    }

    WechatNotifyAck handleWechatNotify(String serial, String nonce, String timestamp, String signature, String body);

    String handleAlipayNotify(Map<String, String> params);
}
