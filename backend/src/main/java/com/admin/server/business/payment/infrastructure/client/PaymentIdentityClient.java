package com.admin.server.business.payment.infrastructure.client;

import com.admin.server.business.payment.application.port.PaymentIdentityPort;
import com.admin.server.common.util.UserDisplayNames;
import com.admin.server.framework.security.core.service.SecurityUtils;
import com.admin.server.platform.iam.api.IdentityFacade;
import com.admin.server.shared.domain.model.Actor;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 支付身份端口实现：从登录态与 {@link IdentityFacade} 组装 {@link Actor}。
 */
@Component("paymentIdentityClient")
@RequiredArgsConstructor
public class PaymentIdentityClient implements PaymentIdentityPort {

    private final IdentityFacade identityFacade;

    @Override
    public Actor currentActor() {
        Long userId = SecurityUtils.getLoginUserIdOrZero();
        if (userId == null || userId <= 0) {
            return new Actor(0L, "system", "系统", false);
        }
        IdentityFacade.UserInfo user = identityFacade.getUser(userId);
        String username = user != null ? user.username() : String.valueOf(userId);
        String displayName = user != null ? UserDisplayNames.of(user.nickname(), user.username()) : username;
        boolean superAdmin = identityFacade.isSuperAdmin(userId);
        return new Actor(userId, username, displayName, superAdmin);
    }
}
