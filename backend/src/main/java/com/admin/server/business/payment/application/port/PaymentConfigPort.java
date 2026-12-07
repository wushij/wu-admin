package com.admin.server.business.payment.application.port;

import cn.hutool.json.JSONObject;

/**
 * 支付配置端口（消费方定义，config 实现）。
 */
public interface PaymentConfigPort {

    String GROUP_PAYMENT = "payment";

    JSONObject getGroupJson(String groupCode);
}
