package com.admin.server.business.workorder.domain.service;

import com.admin.server.business.workorder.domain.model.TicketNo;

import java.util.UUID;

/**
 * 工单编号生成器（无状态领域服务）。
 *
 * <p>保持与旧实现相同的格式：{@code TK + 毫秒时间戳 + 4 位随机大写串}，
 * 保证存量编号规则不变。</p>
 *
 * <p>领域层不得出现框架注解，因此本类不加 {@code @Component}，
 * 由 {@code WorkorderConfig} 显式注册为 Bean。</p>
 */
public class TicketNoGenerator {

    public TicketNo next() {
        return TicketNo.of("TK" + System.currentTimeMillis()
                + UUID.randomUUID().toString().substring(0, 4).toUpperCase());
    }
}
