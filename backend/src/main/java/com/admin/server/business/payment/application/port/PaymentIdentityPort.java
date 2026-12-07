package com.admin.server.business.payment.application.port;

import com.admin.server.shared.domain.model.Actor;

/**
 * 支付业务身份端口（防腐接口，供组装操作人信息）。
 */
public interface PaymentIdentityPort {

    Actor currentActor();
}
