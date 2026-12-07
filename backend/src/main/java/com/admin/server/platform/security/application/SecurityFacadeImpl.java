package com.admin.server.platform.security.application;
import com.admin.server.platform.security.api.SecurityFacade;

import com.admin.server.platform.security.application.AntiBotRiskService;
import com.admin.server.platform.security.application.SecurityEventService;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 安全风控契约实现。
 */
@Service
public class SecurityFacadeImpl implements SecurityFacade {

    private final AntiBotRiskService antiBotRiskService;
    private final SecurityEventService securityEventService;

    public SecurityFacadeImpl(@Lazy AntiBotRiskService antiBotRiskService,
                              SecurityEventService securityEventService) {
        this.antiBotRiskService = antiBotRiskService;
        this.securityEventService = securityEventService;
    }

    @Override
    public int addRisk(String principal, String ip, int delta, String eventType, String action,
                       String uri, String method, String userAgent, String reason) {
        return antiBotRiskService.addRisk(principal, ip, delta, eventType, action, uri, method, userAgent, reason);
    }

    @Override
    public int getRiskScore(String principal) {
        return antiBotRiskService.getRiskScore(principal);
    }

    @Override
    public boolean isBlocked(String ip) {
        return antiBotRiskService.isBlocked(ip);
    }

    @Override
    public void unblockPrincipal(String principal, boolean resetRisk) {
        antiBotRiskService.unblockPrincipal(principal, resetRisk);
    }

    @Override
    public int purgeSecurityEventsBefore(LocalDateTime cutoff) {
        return securityEventService.purgeBefore(cutoff);
    }
}
