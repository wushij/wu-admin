package com.admin.server.platform.iam.application.auth.listener;

import com.admin.server.platform.iam.api.RegisterApprovalDecidedEvent;
import com.admin.server.platform.iam.application.user.UserCommandService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 注册审核结果监听器：审批决策后激活或清理用户。
 *
 * <p>身份上下文不再注入工单上下文的服务，只依赖本模块 {@code api} 包的事件契约；
 * 审批执行方（{@code workorder}）发布该契约，依赖方向保持单向。</p>
 *
 * <p>失败隔离：用户状态回写失败只记录 ERROR，不阻断审批结果；需巡检补偿。</p>
 */
@Slf4j
@Component
public class RegisterAuditListener {

    private final UserCommandService userService;

    public RegisterAuditListener(UserCommandService userService) {
        this.userService = userService;
    }

    @EventListener
    public void onRegisterApprovalDecided(RegisterApprovalDecidedEvent event) {
        if (event.userId() == null || event.userId() <= 0) {
            return;
        }
        try {
            userService.handleRegisterAudit(event.userId(), event.approved());
        } catch (RuntimeException ex) {
            log.error("注册审核结果回写失败 userId={} approved={}，需巡检补偿",
                    event.userId(), event.approved(), ex);
        }
    }
}
