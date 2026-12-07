package com.admin.server.platform.config.infrastructure.client;

import com.admin.server.platform.config.api.WebhookValidatorPort;
import com.admin.server.platform.security.api.WebhookUrlValidator;
import org.springframework.stereotype.Component;

/**
 * Webhook 校验端口实现（防腐层）。
 *
 * <p>委托安全风控的 {@link WebhookUrlValidator}；迁移到 {@code platform/security/api} 后
 * 本类只需更换调用目标。</p>
 */
@Component
public class WebhookValidatorClient implements WebhookValidatorPort {

    @Override
    public void validate(String url) {
        WebhookUrlValidator.validate(url);
    }

    @Override
    public void validateAllowingProxyDns(String url) {
        WebhookUrlValidator.validateAllowingProxyDns(url);
    }
}
