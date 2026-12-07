package com.admin.server.business.workorder.infrastructure.persistence.query;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.admin.server.business.workorder.application.dto.ApprovalPageCriteria;
import com.admin.server.business.workorder.application.dto.view.ApprovalFormView;
import com.admin.server.business.workorder.application.dto.view.ApprovalRecordView;
import com.admin.server.business.workorder.application.port.ApprovalReadPort;
import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.business.workorder.application.visibility.ApprovalVisibilityRules;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.ApprovalFormMapper;
import com.admin.server.business.workorder.infrastructure.persistence.mapper.ApprovalRecordMapper;
import com.admin.server.business.workorder.infrastructure.persistence.po.ApprovalFormPO;
import com.admin.server.business.workorder.infrastructure.persistence.po.ApprovalRecordPO;
import com.admin.server.common.core.PageResult;
import com.admin.server.shared.domain.model.Actor;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 审批单读模型。
 *
 * <p>组织隔离口径与 {@code ApprovalVisibilityRules} 逐条对齐：
 * 本人申请 / 本人审批 / 注册单放行 / 申请人或审批人部门在可见范围内。</p>
 */
@Repository
public class ApprovalReadDao implements ApprovalReadPort {

    private static final String FORM_TYPE_REGISTER = "REGISTER";
    private static final String BIZ_TYPE_REGISTER = "USER_REGISTER";

    private final ApprovalFormMapper approvalFormMapper;
    private final ApprovalRecordMapper approvalRecordMapper;
    private final IdentityPort identityPort;
    private final ApprovalVisibilityRules visibilityRules;

    public ApprovalReadDao(ApprovalFormMapper approvalFormMapper,
                           ApprovalRecordMapper approvalRecordMapper,
                           IdentityPort identityPort,
                           ApprovalVisibilityRules visibilityRules) {
        this.approvalFormMapper = approvalFormMapper;
        this.approvalRecordMapper = approvalRecordMapper;
        this.identityPort = identityPort;
        this.visibilityRules = visibilityRules;
    }

    public PageResult<ApprovalFormView> page(ApprovalPageCriteria criteria, Actor actor,
                                           DataScopePort.Scope scope) {
        LambdaQueryWrapper<ApprovalFormPO> wrapper = baseWrapper(criteria);
        applyScope(wrapper, actor, scope);
        wrapper.orderByDesc(ApprovalFormPO::getCreateTime);

        Page<ApprovalFormPO> page = approvalFormMapper.selectPage(
                new Page<>(criteria.pageNo(), criteria.pageSize()), wrapper);
        List<ApprovalFormView> records = page.getRecords().stream().map(this::toView).toList();
        fillUserNames(records);
        return PageResult.of(records, page.getTotal());
    }

    public PageResult<ApprovalFormView> pageDeleted(ApprovalPageCriteria criteria, Actor actor,
                                                  DataScopePort.Scope scope) {
        boolean isAll = (actor != null && actor.superAdmin()) || (scope != null && scope.isAll());
        List<Long> deptIds = isAll ? null : (scope == null ? List.of() : scope.visibleDeptIds());
        Long currentUserId = actor == null ? null : actor.userId();
        boolean canHandleRegister = !isAll && currentUserId != null && visibilityRules.canHandleRegisterForm(currentUserId);
        IPage<ApprovalFormPO> page = approvalFormMapper.selectDeletedPage(
                new Page<>(criteria.pageNo(), criteria.pageSize()),
                criteria.title(), criteria.formType(), criteria.status(),
                deptIds, canHandleRegister, currentUserId);
        List<ApprovalFormView> records = page.getRecords().stream().map(this::toView).toList();
        fillUserNames(records);
        return PageResult.of(records, page.getTotal());
    }

    public ApprovalFormView findById(Long id) {
        ApprovalFormPO po = approvalFormMapper.selectById(id);
        if (po == null) {
            return null;
        }
        ApprovalFormView vo = toView(po);
        fillUserNames(List.of(vo));
        return vo;
    }

    /**
     * 导出专用分页：按调用方是否具备全量查询权限决定是否限制为「本人申请或审批」。
     *
     * <p>与列表页的可见性规则不同，导出沿用旧行为，避免导出范围发生变化。</p>
     */
    public PageResult<ApprovalFormView> exportPage(int pageNo, int pageSize, String title,
                                                 String formType, String status,
                                                 boolean canQueryAll, Long userId) {
        LambdaQueryWrapper<ApprovalFormPO> wrapper = new LambdaQueryWrapper<>();
        if (title != null && !title.isEmpty()) {
            wrapper.like(ApprovalFormPO::getTitle, title);
        }
        if (formType != null && !formType.isEmpty()) {
            wrapper.eq(ApprovalFormPO::getFormType, formType);
        }
        if (status != null && !status.isEmpty()) {
            wrapper.eq(ApprovalFormPO::getStatus, status);
        }
        if (!canQueryAll) {
            wrapper.and(w -> w.eq(ApprovalFormPO::getApplicantUserId, userId)
                    .or().eq(ApprovalFormPO::getApproverUserId, userId));
        }
        wrapper.orderByDesc(ApprovalFormPO::getCreateTime);
        Page<ApprovalFormPO> page = approvalFormMapper.selectPage(
                new Page<>(pageNo, pageSize), wrapper);
        List<ApprovalFormView> records = page.getRecords().stream().map(this::toView).toList();
        fillUserNames(records);
        return PageResult.of(records, page.getTotal());
    }

    /**
     * 待审批数量。
     *
     * @param includeRegister 是否把全部注册审核单计入（具备注册审核权限的用户）
     */
    public long countPending(Long approverUserId, boolean includeRegister) {
        if (approverUserId == null || approverUserId <= 0) {
            return 0L;
        }
        LambdaQueryWrapper<ApprovalFormPO> wrapper = new LambdaQueryWrapper<ApprovalFormPO>()
                .eq(ApprovalFormPO::getStatus, "SUBMITTED");
        if (includeRegister) {
            wrapper.and(w -> w.eq(ApprovalFormPO::getApproverUserId, approverUserId)
                    .or().eq(ApprovalFormPO::getFormType, FORM_TYPE_REGISTER));
        } else {
            wrapper.eq(ApprovalFormPO::getApproverUserId, approverUserId);
        }
        Long count = approvalFormMapper.selectCount(wrapper);
        return count == null ? 0L : count;
    }

    public List<ApprovalRecordView> listRecords(Long formId) {
        ApprovalFormPO form = approvalFormMapper.selectById(formId);
        List<ApprovalRecordPO> list = approvalRecordMapper.selectList(
                new LambdaQueryWrapper<ApprovalRecordPO>()
                        .eq(ApprovalRecordPO::getFormId, formId)
                        .orderByAsc(ApprovalRecordPO::getCreateTime));

        Set<Long> userIds = list.stream()
                .map(ApprovalRecordPO::getOperatorUserId)
                .filter(id -> id != null && id > 0)
                .collect(Collectors.toSet());
        Map<Long, IdentityPort.UserInfo> users = loadUsers(userIds);

        String registerDisplayName = form == null ? null : displayNameFromContent(form.getContent());
        return list.stream().map(po -> {
            ApprovalRecordView vo = new ApprovalRecordView();
            vo.setId(po.getId());
            vo.setFormId(po.getFormId());
            vo.setOperatorUserId(po.getOperatorUserId());
            vo.setAction(po.getAction());
            vo.setRemark(po.getRemark());
            vo.setCreateTime(po.getCreateTime());
            String operatorName = displayName(users, po.getOperatorUserId());
            // 注册单申请人可能已被驳回删除，此时从 content JSON 还原展示名
            if (form != null && FORM_TYPE_REGISTER.equals(form.getFormType())
                    && "SUBMIT".equals(po.getAction())
                    && isBlankOrDash(operatorName) && registerDisplayName != null) {
                operatorName = registerDisplayName;
            }
            vo.setOperatorName(operatorName);
            return vo;
        }).toList();
    }

    private LambdaQueryWrapper<ApprovalFormPO> baseWrapper(ApprovalPageCriteria criteria) {
        LambdaQueryWrapper<ApprovalFormPO> wrapper = new LambdaQueryWrapper<>();
        if (criteria.title() != null && !criteria.title().isEmpty()) {
            wrapper.like(ApprovalFormPO::getTitle, criteria.title());
        }
        if (criteria.formType() != null && !criteria.formType().isEmpty()) {
            wrapper.eq(ApprovalFormPO::getFormType, criteria.formType());
        }
        if (criteria.status() != null && !criteria.status().isEmpty()) {
            wrapper.eq(ApprovalFormPO::getStatus, criteria.status());
        }
        return wrapper;
    }

    private void applyScope(LambdaQueryWrapper<ApprovalFormPO> wrapper, Actor actor, DataScopePort.Scope scope) {
        if (actor == null || actor.superAdmin()) {
            return;
        }
        if (scope != null && scope.isAll()) {
            return;
        }
        boolean canHandleRegister = visibilityRules.canHandleRegisterForm(actor.userId());
        wrapper.and(w -> {
            w.eq(ApprovalFormPO::getApplicantUserId, actor.userId())
                    .or().eq(ApprovalFormPO::getApproverUserId, actor.userId());
            if (canHandleRegister) {
                w.or().eq(ApprovalFormPO::getFormType, FORM_TYPE_REGISTER);
            }
            if (scope != null && !scope.isEmpty()) {
                String placeholders = ScopeSqlSupport.indexedPlaceholders(scope.visibleDeptIds().size());
                w.or().exists(
                        "SELECT 1 FROM sys_user u WHERE u.id = sys_approval_form.applicant_user_id "
                                + "AND u.deleted = 0 AND u.dept_id IN (" + placeholders + ")",
                        scope.visibleDeptIds().toArray());
                w.or().exists(
                        "SELECT 1 FROM sys_user u WHERE u.id = sys_approval_form.approver_user_id "
                                + "AND u.deleted = 0 AND u.dept_id IN (" + placeholders + ")",
                        scope.visibleDeptIds().toArray());
            }
        });
    }

    private ApprovalFormView toView(ApprovalFormPO po) {
        ApprovalFormView vo = new ApprovalFormView();
        vo.setId(po.getId());
        vo.setFormNo(po.getFormNo());
        vo.setFormType(po.getFormType());
        vo.setTitle(po.getTitle());
        vo.setContent(po.getContent());
        vo.setStatus(po.getStatus());
        vo.setApplicantUserId(po.getApplicantUserId());
        vo.setApproverUserId(po.getApproverUserId());
        vo.setResultRemark(po.getResultRemark());
        vo.setCreateTime(po.getCreateTime());
        vo.setUpdateTime(po.getUpdateTime());
        return vo;
    }

    private void fillUserNames(List<ApprovalFormView> forms) {
        Set<Long> userIds = forms.stream()
                .flatMap(f -> java.util.stream.Stream.of(f.getApplicantUserId(), f.getApproverUserId()))
                .filter(id -> id != null && id > 0)
                .collect(Collectors.toSet());
        Map<Long, IdentityPort.UserInfo> users = loadUsers(userIds);
        for (ApprovalFormView vo : forms) {
            String applicantName = displayName(users, vo.getApplicantUserId());
            if ("-".equals(applicantName) && FORM_TYPE_REGISTER.equals(vo.getFormType())) {
                String fromContent = displayNameFromContent(vo.getContent());
                if (fromContent != null) {
                    applicantName = fromContent;
                }
            }
            vo.setApplicantName(applicantName);
            vo.setApproverName(displayName(users, vo.getApproverUserId()));
        }
    }

    private Map<Long, IdentityPort.UserInfo> loadUsers(Set<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        return identityPort.getUsers(userIds);
    }

    private String displayName(Map<Long, IdentityPort.UserInfo> users, Long userId) {
        if (userId == null || userId <= 0) {
            return "-";
        }
        IdentityPort.UserInfo user = users.get(userId);
        if (user == null) {
            return "-";
        }
        if (user.nickname() != null && !user.nickname().isBlank()) {
            return user.nickname();
        }
        return user.username() == null ? "-" : user.username();
    }

    private boolean isBlankOrDash(String name) {
        return name == null || name.isBlank() || "-".equals(name);
    }

    /**
     * 注册审批单 content 中的展示名（用户被驳回删除后仍可从 JSON 还原）。
     */
    private String displayNameFromContent(String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        try {
            JSONObject obj = JSONUtil.parseObj(content);
            if (!BIZ_TYPE_REGISTER.equals(obj.getStr("bizType"))) {
                return null;
            }
            String nickname = obj.getStr("nickname");
            if (nickname != null && !nickname.isBlank()) {
                return nickname.trim();
            }
            String username = obj.getStr("username");
            return username != null && !username.isBlank() ? username.trim() : null;
        } catch (Exception ignored) {
            return null;
        }
    }
}
