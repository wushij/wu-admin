package com.admin.server.business.payment.interfaces.controller;

import com.admin.server.business.payment.application.port.PayNotifyPort;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

/**
 * 支付与退款异步回调（微信 / 支付宝，白名单匿名可达）
 */
@Tag(name = "支付回调")
@RestController
@RequiredArgsConstructor
public class PayNotifyController {

    private final PayNotifyPort payNotifyPort;

    @Operation(summary = "微信支付/退款异步通知")
    @PostMapping({"/pay/notify/wechat", "/pay/notify/wechat/refund"})
    public ResponseEntity<Map<String, String>> wechatNotify(HttpServletRequest request, @RequestBody String body) {
        PayNotifyPort.WechatNotifyAck ack = payNotifyPort.handleWechatNotify(
                request.getHeader("Wechatpay-Serial"),
                request.getHeader("Wechatpay-Nonce"),
                request.getHeader("Wechatpay-Timestamp"),
                request.getHeader("Wechatpay-Signature"),
                body);
        Map<String, String> payload = new HashMap<>();
        payload.put("code", ack.code());
        payload.put("message", ack.message());
        return ResponseEntity.status(ack.httpStatus()).body(payload);
    }

    @Operation(summary = "支付宝支付/退款异步通知")
    @PostMapping("/pay/notify/alipay")
    public String alipayNotify(HttpServletRequest request) {
        Map<String, String> params = new HashMap<>();
        request.getParameterMap().forEach((key, values) -> {
            if (values != null && values.length > 0) {
                params.put(key, values[0]);
            }
        });
        return payNotifyPort.handleAlipayNotify(params);
    }
}
