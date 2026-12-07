package com.admin.server.platform.iam.infrastructure.client;

import com.admin.server.framework.mybatis.AuditUserProvider;
import com.admin.server.framework.security.core.service.SecurityUtils;
import org.springframework.stereotype.Component;

/**
 * 审计用户提供者实现（过渡期）。
 *
 * <p>迁移到 {@code platform/iam} 后本类位置调整，逻辑不变。</p>
 */
@Component
public class AuditUserProviderImpl implements AuditUserProvider {

    @Override
    public String currentUsername() {
        String username = SecurityUtils.getLoginUsername();
        return username != null ? username : "";
    }
}
