package com.admin.server.platform.config.api;

/**
 * Webhook / 外部接口地址校验契约。
 *
 * <p>配置中心需要校验告警 webhook 与自定义搜索引擎地址（含 SSRF 防护），
 * 但校验实现属于安全风控能力。通过本契约隔离，配置中心迁入 {@code platform/config}
 * 后不会反向依赖 {@code platform/security} 的具体实现。</p>
 */
public interface WebhookValidatorPort {

    /**
     * 校验告警 webhook：禁止回环、私网、链路本地地址。
     *
     * @throws IllegalArgumentException 地址非法
     */
    void validate(String url);

    /**
     * 校验允许代理 DNS 的外部接口地址。
     *
     * @throws IllegalArgumentException 地址非法
     */
    void validateAllowingProxyDns(String url);
}
