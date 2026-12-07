package com.admin.server.business.workorder.infrastructure.listener;

import com.admin.server.business.workorder.application.command.ApprovalSubmitAppService;
import com.admin.server.business.workorder.application.dto.RegisterApplicantData;
import com.admin.server.platform.iam.api.RegisterSubmittedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 注册提交监听器：把身份上下文的注册事件转成注册审核单。
 *
 * <p>这样 {@code iam} 不需要认识 {@code workorder}，两者只依赖 {@code iam/api} 的集成事件契约，
 * 依赖方向保持 {@code business → platform/*.api} 单向。</p>
 *
 * <p>失败隔离：审批单创建失败只记录 ERROR，不阻断注册主流程；运营可通过
 * 「待审核用户无审批单」巡检补建。</p>
 */
@Slf4j
@Component
public class RegisterApprovalListener {

    private final ApprovalSubmitAppService approvalSubmitAppService;

    public RegisterApprovalListener(ApprovalSubmitAppService approvalSubmitAppService) {
        this.approvalSubmitAppService = approvalSubmitAppService;
    }

    @EventListener
    public void onRegisterSubmitted(RegisterSubmittedEvent event) {
        try {
            approvalSubmitAppService.createRegisterForm(new RegisterApplicantData(
                    event.userId(), event.username(), event.nickname(), event.mobile()));
        } catch (RuntimeException ex) {
            log.error("注册审核单创建失败 userId={}，需巡检补建", event.userId(), ex);
        }
    }
}
