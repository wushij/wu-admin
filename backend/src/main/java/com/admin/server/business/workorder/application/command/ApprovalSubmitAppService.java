package com.admin.server.business.workorder.application.command;

import cn.hutool.json.JSONObject;
import com.admin.server.business.workorder.application.dto.ApprovalCreateData;
import com.admin.server.business.workorder.application.dto.RegisterApplicantData;
import com.admin.server.business.workorder.application.port.ApprovalConfigPort;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.domain.event.ApprovalSubmittedEvent;
import com.admin.server.business.workorder.domain.model.ApprovalForm;
import com.admin.server.business.workorder.domain.model.ApprovalRecord;
import com.admin.server.business.workorder.domain.repository.ApprovalFormRepository;
import com.admin.server.business.workorder.domain.repository.ApprovalRecordRepository;
import com.admin.server.business.workorder.domain.service.ApprovalNoGenerator;
import com.admin.server.shared.domain.event.DomainEventPublisher;
import com.admin.server.shared.domain.model.Actor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * 提交审批单用例。
 *
 * <p>同时承载普通审批单与注册审核单的创建。注册审核单的审核人解析规则与旧实现一致：
 * 优先取系统配置的审核人（过滤停用用户、保持配置顺序），否则取超管，最后兜底 1L。</p>
 */
@Service
public class ApprovalSubmitAppService {

    private static final String FORM_TYPE_REGISTER = "REGISTER";
    private static final String BIZ_TYPE_REGISTER = "USER_REGISTER";

    private final ApprovalFormRepository formRepository;
    private final ApprovalRecordRepository recordRepository;
    private final ApprovalNoGenerator noGenerator;
    private final ApprovalConfigPort approvalConfigPort;
    private final IdentityPort identityPort;
    private final DomainEventPublisher eventPublisher;

    public ApprovalSubmitAppService(ApprovalFormRepository formRepository,
                                    ApprovalRecordRepository recordRepository,
                                    ApprovalNoGenerator noGenerator,
                                    ApprovalConfigPort approvalConfigPort,
                                    IdentityPort identityPort,
                                    DomainEventPublisher eventPublisher) {
        this.formRepository = formRepository;
        this.recordRepository = recordRepository;
        this.noGenerator = noGenerator;
        this.approvalConfigPort = approvalConfigPort;
        this.identityPort = identityPort;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long submit(ApprovalCreateData data, Actor actor) {
        ApprovalForm form = ApprovalForm.create(
                noGenerator.nextApproval(),
                data.formType(),
                data.title(),
                data.content(),
                actor.userId(),
                data.approverUserId());

        formRepository.save(form);
        recordRepository.save(ApprovalRecord.create(
                form.getId(), actor.userId(), "SUBMIT", data.content()));

        eventPublisher.publish(new ApprovalSubmittedEvent(
                form.getId(),
                form.getFormNo().value(),
                form.getFormType(),
                form.getApplicantUserId(),
                form.getApproverUserId(),
                excludeSelf(List.of(form.getApproverUserId()), actor.userId()),
                LocalDateTime.now()));
        return form.getId();
    }

    /**
     * 创建注册审核单（由注册流程调用）。
     *
     * <p>同一用户已有待审批的注册单时不重复创建，保证幂等。</p>
     *
     * @return 新建审批单 ID；已存在待审批单时返回 {@code null}
     */
    @Transactional(rollbackFor = Exception.class)
    public Long createRegisterForm(RegisterApplicantData applicant) {
        if (applicant == null || applicant.userId() == null || applicant.userId() <= 0) {
            return null;
        }
        if (formRepository.existsSubmittedRegister(applicant.userId())) {
            return null;
        }

        List<Long> approverIds = resolveRegisterApproverUserIds();
        Long primaryApprover = approverIds.get(0);

        ApprovalForm form = ApprovalForm.create(
                noGenerator.nextRegister(),
                FORM_TYPE_REGISTER,
                "用户注册审核 - " + applicant.username(),
                buildRegisterContent(applicant),
                applicant.userId(),
                primaryApprover);

        formRepository.save(form);
        recordRepository.save(ApprovalRecord.create(
                form.getId(), applicant.userId(), "SUBMIT", "用户提交注册，等待管理员审核"));

        eventPublisher.publish(new ApprovalSubmittedEvent(
                form.getId(),
                form.getFormNo().value(),
                form.getFormType(),
                form.getApplicantUserId(),
                form.getApproverUserId(),
                excludeSelf(approverIds, applicant.userId()),
                LocalDateTime.now()));
        // 注册单需要通知全部审核人，事件里已携带完整 notifyUserIds
        return form.getId();
    }

    private List<Long> excludeSelf(List<Long> userIds, Long selfUserId) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        return userIds.stream()
                .filter(id -> id != null && id > 0 && !id.equals(selfUserId))
                .distinct()
                .toList();
    }

    private String buildRegisterContent(RegisterApplicantData applicant) {
        JSONObject obj = new JSONObject();
        obj.set("bizType", BIZ_TYPE_REGISTER);
        obj.set("userId", applicant.userId());
        obj.set("username", applicant.username());
        obj.set("nickname", applicant.nickname());
        obj.set("mobile", applicant.mobile());
        return obj.toString();
    }

    /**
     * 解析注册审核人：配置列表 → 超管 → 兜底 1L。
     */
    private List<Long> resolveRegisterApproverUserIds() {
        List<Long> configured = approvalConfigPort.registerAuditorUserIds();
        if (configured != null && !configured.isEmpty()) {
            Map<Long, IdentityPort.UserInfo> users = identityPort.getUsers(configured);
            List<Long> ordered = new ArrayList<>();
            for (Long id : configured) {
                IdentityPort.UserInfo user = users.get(id);
                if (user != null && user.enabled()) {
                    ordered.add(id);
                }
            }
            if (!ordered.isEmpty()) {
                return ordered;
            }
        }
        List<Long> superAdminIds = identityPort.listEnabledUsers().stream()
                .filter(u -> identityPort.hasRole(u.id(), "super_admin"))
                .sorted(Comparator.comparing(IdentityPort.UserInfo::id))
                .map(IdentityPort.UserInfo::id)
                .toList();
        if (!superAdminIds.isEmpty()) {
            return superAdminIds;
        }
        return List.of(1L);
    }
}
