package com.admin.server.business.workorder.infrastructure.config;

import com.admin.server.business.workorder.application.port.ApprovalConfigPort;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.application.visibility.ApprovalVisibilityRules;
import com.admin.server.business.workorder.application.visibility.TicketVisibilityRules;
import com.admin.server.business.workorder.domain.service.ApprovalNoGenerator;
import com.admin.server.business.workorder.domain.service.TicketNoGenerator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * workorder 领域 Bean 装配。
 *
 * <p>领域对象与领域服务不加框架注解，统一在此注册。</p>
 */
@Configuration
public class WorkorderConfig {

    @Bean
    public TicketVisibilityRules ticketVisibilityRules(IdentityPort identityPort) {
        return new TicketVisibilityRules(identityPort);
    }

    @Bean
    public ApprovalVisibilityRules approvalVisibilityRules(IdentityPort identityPort,
                                                           ApprovalConfigPort approvalConfigPort) {
        return new ApprovalVisibilityRules(identityPort, approvalConfigPort);
    }

    @Bean
    public TicketNoGenerator ticketNoGenerator() {
        return new TicketNoGenerator();
    }

    @Bean
    public ApprovalNoGenerator approvalNoGenerator() {
        return new ApprovalNoGenerator();
    }
}
