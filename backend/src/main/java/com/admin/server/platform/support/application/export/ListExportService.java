package com.admin.server.platform.support.application.export;
import lombok.RequiredArgsConstructor;

import com.admin.server.platform.support.api.WorkorderDataPort;
import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.framework.export.ExportFormat;
import com.admin.server.framework.export.ExportHelper;
import com.admin.server.framework.export.ExportScope;
import com.admin.server.framework.security.core.service.SecurityUtils;
import com.admin.server.platform.config.api.LoginLogFacade;
import com.admin.server.platform.support.infrastructure.persistence.po.ApiAccessLogDO;
import com.admin.server.platform.support.infrastructure.persistence.po.OperLogDO;
import com.admin.server.common.util.UserDisplayNames;
import com.admin.server.platform.iam.api.OrgQueryFacade;
import com.admin.server.platform.iam.api.UserExportFacade;
import com.admin.server.platform.support.api.OnlineUserFacade;
import com.admin.server.platform.support.application.export.row.*;
import com.admin.server.platform.support.application.monitor.ApiAccessLogService;
import com.admin.server.platform.support.application.operlog.OperLogService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ListExportService {

    private final UserExportFacade userExportFacade;
    private final LoginLogFacade loginLogFacade;
    private final OperLogService operLogService;
    private final WorkorderDataPort workorderDataPort;
    private final ApiAccessLogService apiAccessLogService;
    private final OnlineUserFacade onlineUserFacade;
    private final OrgQueryFacade orgQueryFacade;

    private static final String DICT_TICKET_STATUS = "sys_ticket_status";
    private static final String DICT_TICKET_PRIORITY = "sys_ticket_priority";
    private static final String DICT_APPROVAL_FORM_TYPE = "sys_approval_form_type";
    private static final String DICT_APPROVAL_STATUS = "sys_approval_status";

    public void exportUsers(HttpServletResponse response, ExportFormat format, ExportScope scope,
                            Integer pageNo, Integer pageSize,
                            String username, String mobile, Integer status, Long deptId, Long postId)
            throws IOException {
        String filename = ExportHelper.buildFilename("用户列表", format);
        if (scope == ExportScope.PAGE) {
            PageResult<UserExportFacade.UserExportInfo> page = userExportFacade.pageUsers(
                    new UserExportFacade.UserPageQuery(
                            pageNo == null ? 1 : pageNo, pageSize == null ? 10 : pageSize,
                            null, username, mobile, status, deptId, postId));
            ExportHelper.writeOnce(response, format, filename, UserExportRow.class, "用户列表",
                    toUserRows(page.getList()));
            return;
        }
        ExportHelper.writeBatched(response, format, filename, UserExportRow.class, "用户列表",
                (pn, ps) -> toUserRows(userExportFacade.pageUsers(
                        new UserExportFacade.UserPageQuery(pn, ps, null, username, mobile, status, deptId, postId))
                        .getList()));
    }

    public void exportLoginLogs(HttpServletResponse response, ExportFormat format, ExportScope scope,
                                Integer pageNo, Integer pageSize,
                                String username, String ipaddr, Integer status) throws IOException {
        String filename = ExportHelper.buildFilename("登录日志", format);
        if (scope == ExportScope.PAGE) {
            PageResult<LoginLogFacade.LoginLogInfo> page = loginLogFacade.page(
                    pageNo == null ? 1 : pageNo, pageSize == null ? 10 : pageSize, username, ipaddr, status);
            ExportHelper.writeOnce(response, format, filename, LoginLogExportRow.class, "登录日志",
                    toLoginLogRows(page.getList()));
            return;
        }
        ExportHelper.writeBatched(response, format, filename, LoginLogExportRow.class, "登录日志",
                (pn, ps) -> toLoginLogRows(
                        loginLogFacade.page(pn, ps, username, ipaddr, status).getList()));
    }

    public void exportOperLogs(HttpServletResponse response, ExportFormat format, ExportScope scope,
                               Integer pageNo, Integer pageSize,
                               String title, String operName, Integer status) throws IOException {
        String filename = ExportHelper.buildFilename("操作日志", format);
        if (scope == ExportScope.PAGE) {
            PageResult<OperLogDO> page = operLogService.page(
                    pageNo == null ? 1 : pageNo, pageSize == null ? 10 : pageSize, title, operName, status);
            ExportHelper.writeOnce(response, format, filename, OperLogExportRow.class, "操作日志",
                    toOperLogRows(page.getList()));
            return;
        }
        ExportHelper.writeBatched(response, format, filename, OperLogExportRow.class, "操作日志",
                (pn, ps) -> toOperLogRows(operLogService.page(pn, ps, title, operName, status).getList()));
    }

    public void exportTickets(HttpServletResponse response, ExportFormat format, ExportScope scope,
                              Integer pageNo, Integer pageSize,
                              String title, String status, String priority, Long assigneeUserId) throws IOException {
        Long currentUserId = SecurityUtils.getLoginUserId();
        String filename = ExportHelper.buildFilename("工单列表", format);
        if (scope == ExportScope.PAGE) {
            List<WorkorderDataPort.TicketRow> rows = workorderDataPort.exportTickets(
                    pageNo == null || pageNo <= 0 ? 1 : pageNo,
                    pageSize == null || pageSize <= 0 ? 10 : pageSize,
                    title, status, priority, assigneeUserId, currentUserId);
            ExportHelper.writeOnce(response, format, filename, TicketExportRow.class, "工单列表",
                    toTicketRows(rows));
            return;
        }
        ExportHelper.writeBatched(response, format, filename, TicketExportRow.class, "工单列表",
                (pn, ps) -> toTicketRows(workorderDataPort.exportTickets(
                        pn, ps, title, status, priority, assigneeUserId, currentUserId)));
    }

    public void exportApprovals(HttpServletResponse response, ExportFormat format, ExportScope scope,
                                Integer pageNo, Integer pageSize,
                                String title, String formType, String status) throws IOException {
        Long currentUserId = SecurityUtils.getLoginUserId();
        String filename = ExportHelper.buildFilename("审批单列表", format);
        if (scope == ExportScope.PAGE) {
            List<WorkorderDataPort.ApprovalRow> rows = workorderDataPort.exportApprovals(
                    pageNo == null || pageNo <= 0 ? 1 : pageNo,
                    pageSize == null || pageSize <= 0 ? 10 : pageSize,
                    title, formType, status, currentUserId);
            ExportHelper.writeOnce(response, format, filename, ApprovalExportRow.class, "审批单列表",
                    toApprovalRows(rows));
            return;
        }
        ExportHelper.writeBatched(response, format, filename, ApprovalExportRow.class, "审批单列表",
                (pn, ps) -> toApprovalRows(workorderDataPort.exportApprovals(
                        pn, ps, title, formType, status, currentUserId)));
    }

    public void exportApiAccess(HttpServletResponse response, ExportFormat format, ExportScope scope,
                                Integer pageNo, Integer pageSize,
                                Long userId, String apiPath, String method, Integer success,
                                LocalDateTime startTime, LocalDateTime endTime) throws IOException {
        String filename = ExportHelper.buildFilename("API访问日志", format);
        if (scope == ExportScope.PAGE) {
            PageResult<ApiAccessLogDO> page = apiAccessLogService.page(
                    pageNo == null ? 1 : pageNo, pageSize == null ? 20 : pageSize,
                    userId, apiPath, method, success, startTime, endTime);
            ExportHelper.writeOnce(response, format, filename, ApiAccessExportRow.class, "API访问日志",
                    toApiAccessRows(page.getList()));
            return;
        }
        ExportHelper.writeBatched(response, format, filename, ApiAccessExportRow.class, "API访问日志",
                (pn, ps) -> toApiAccessRows(apiAccessLogService.page(
                        pn, ps, userId, apiPath, method, success, startTime, endTime).getList()));
    }

    public void exportOnlineUsers(HttpServletResponse response, ExportFormat format, ExportScope scope,
                                  Integer pageNo, Integer pageSize) throws IOException {
        String filename = ExportHelper.buildFilename("在线用户", format);
        List<OnlineUserFacade.OnlineUserInfo> all = onlineUserFacade.listOnlineUsers();
        if (scope == ExportScope.PAGE) {
            int pn = pageNo == null || pageNo <= 0 ? 1 : pageNo;
            int ps = pageSize == null || pageSize <= 0 ? 10 : pageSize;
            int from = (pn - 1) * ps;
            List<OnlineUserFacade.OnlineUserInfo> slice = from >= all.size()
                    ? List.of()
                    : all.subList(from, Math.min(from + ps, all.size()));
            ExportHelper.writeOnce(response, format, filename, OnlineUserExportRow.class, "在线用户",
                    toOnlineUserRows(slice));
            return;
        }
        ExportHelper.writeOnce(response, format, filename, OnlineUserExportRow.class, "在线用户",
                toOnlineUserRows(all));
    }

    private PageParam pageParam(Integer pageNo, Integer pageSize) {
        PageParam param = new PageParam();
        param.setPageNo(pageNo == null || pageNo <= 0 ? 1 : pageNo);
        param.setPageSize(pageSize == null || pageSize <= 0 ? 10 : pageSize);
        return param;
    }

    private Map<String, String> dictValueLabelMap(String dictType) {
        return orgQueryFacade.dictLabelMap(dictType);
    }

    private String dictLabel(Map<String, String> labelMap, String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        return labelMap.getOrDefault(value.trim(), value);
    }

    private List<UserExportRow> toUserRows(List<UserExportFacade.UserExportInfo> users) {
        if (users == null || users.isEmpty()) {
            return List.of();
        }
        Set<Long> roleIds = users.stream()
                .filter(u -> u.roleIds() != null)
                .flatMap(u -> u.roleIds().stream())
                .collect(Collectors.toSet());
        Map<Long, String> roleNameMap = new HashMap<>();
        if (!roleIds.isEmpty()) {
            for (OrgQueryFacade.RoleInfo role : orgQueryFacade.listRoles(roleIds)) {
                if (role != null) {
                    roleNameMap.put(role.id(), role.name());
                }
            }
        }
        List<UserExportRow> rows = new ArrayList<>(users.size());
        for (UserExportFacade.UserExportInfo user : users) {
            UserExportRow row = new UserExportRow();
            row.setId(user.id());
            row.setUsername(user.username());
            row.setNickname(user.nickname());
            row.setMobile(user.mobile());
            row.setEmail(user.email());
            row.setDeptName(user.deptName());
            row.setPostNames(user.postNames());
            if (user.roleIds() != null && !user.roleIds().isEmpty()) {
                row.setRoleNames(user.roleIds().stream()
                        .map(roleNameMap::get)
                        .filter(Objects::nonNull)
                        .collect(Collectors.joining("、")));
            }
            row.setStatusText(ExportLabelHelper.userStatus(user.status()));
            row.setCreateTime(ExportLabelHelper.formatDateTime(user.createTime()));
            rows.add(row);
        }
        return rows;
    }

    private List<LoginLogExportRow> toLoginLogRows(List<LoginLogFacade.LoginLogInfo> logs) {
        if (logs == null || logs.isEmpty()) {
            return List.of();
        }
        List<LoginLogExportRow> rows = new ArrayList<>(logs.size());
        for (LoginLogFacade.LoginLogInfo log : logs) {
            LoginLogExportRow row = new LoginLogExportRow();
            row.setId(log.id());
            row.setUsername(log.username());
            row.setIpaddr(log.ipaddr());
            row.setLoginLocation(log.loginLocation());
            row.setBrowser(log.browser());
            row.setOs(log.os());
            row.setStatusText(ExportLabelHelper.successFlag(log.status()));
            row.setMsg(log.msg());
            row.setLoginTime(ExportLabelHelper.formatDateTime(log.loginTime()));
            rows.add(row);
        }
        return rows;
    }

    private List<OperLogExportRow> toOperLogRows(List<OperLogDO> logs) {
        if (logs == null || logs.isEmpty()) {
            return List.of();
        }
        List<OperLogExportRow> rows = new ArrayList<>(logs.size());
        for (OperLogDO log : logs) {
            OperLogExportRow row = new OperLogExportRow();
            row.setId(log.getId());
            row.setTitle(log.getTitle());
            row.setBusinessTypeText(ExportLabelHelper.operBusinessType(log.getBusinessType()));
            row.setOperName(log.getOperName());
            row.setRequestMethod(log.getRequestMethod());
            row.setOperUrl(log.getOperUrl());
            row.setOperIp(log.getOperIp());
            row.setStatusText(ExportLabelHelper.successFlag(log.getStatus()));
            row.setCostTime(log.getCostTime());
            row.setOperTime(ExportLabelHelper.formatDateTime(log.getOperTime()));
            rows.add(row);
        }
        return rows;
    }

    private List<TicketExportRow> toTicketRows(List<WorkorderDataPort.TicketRow> tickets) {
        if (tickets == null || tickets.isEmpty()) {
            return List.of();
        }
        Map<String, String> statusLabels = dictValueLabelMap(DICT_TICKET_STATUS);
        Map<String, String> priorityLabels = dictValueLabelMap(DICT_TICKET_PRIORITY);
        List<TicketExportRow> rows = new ArrayList<>(tickets.size());
        for (WorkorderDataPort.TicketRow ticket : tickets) {
            TicketExportRow row = new TicketExportRow();
            row.setTicketNo(ticket.ticketNo());
            row.setTitle(ticket.title());
            row.setStatus(dictLabel(statusLabels, ticket.status()));
            row.setPriority(dictLabel(priorityLabels, ticket.priority()));
            row.setCreatorName(ticket.creatorName());
            row.setAssigneeName(ticket.assigneeName());
            row.setDeadline(ExportLabelHelper.formatDateTime(ticket.deadline()));
            row.setCreateTime(ExportLabelHelper.formatDateTime(ticket.createTime()));
            rows.add(row);
        }
        return rows;
    }

    private List<ApprovalExportRow> toApprovalRows(List<WorkorderDataPort.ApprovalRow> forms) {
        if (forms == null || forms.isEmpty()) {
            return List.of();
        }
        Map<String, String> formTypeLabels = dictValueLabelMap(DICT_APPROVAL_FORM_TYPE);
        Map<String, String> statusLabels = dictValueLabelMap(DICT_APPROVAL_STATUS);
        List<ApprovalExportRow> rows = new ArrayList<>(forms.size());
        for (WorkorderDataPort.ApprovalRow form : forms) {
            ApprovalExportRow row = new ApprovalExportRow();
            row.setFormNo(form.formNo());
            row.setTitle(form.title());
            row.setFormType(dictLabel(formTypeLabels, form.formType()));
            row.setStatus(dictLabel(statusLabels, form.status()));
            row.setApplicantName(form.applicantName());
            row.setApproverName(form.approverName());
            row.setCreateTime(ExportLabelHelper.formatDateTime(form.createTime()));
            row.setUpdateTime(ExportLabelHelper.formatDateTime(form.updateTime()));
            rows.add(row);
        }
        return rows;
    }

    private List<ApiAccessExportRow> toApiAccessRows(List<ApiAccessLogDO> logs) {
        if (logs == null || logs.isEmpty()) {
            return List.of();
        }
        List<ApiAccessExportRow> rows = new ArrayList<>(logs.size());
        for (ApiAccessLogDO log : logs) {
            ApiAccessExportRow row = new ApiAccessExportRow();
            row.setId(log.getId());
            row.setUsername(log.getUsername());
            row.setMethod(log.getMethod());
            row.setApiPath(log.getApiPath());
            row.setSuccessText(ExportLabelHelper.apiSuccess(log.getSuccess()));
            row.setDurationMs(log.getCostTime());
            row.setClientIp(log.getIp());
            row.setStartTime(ExportLabelHelper.formatDateTime(log.getStartTime()));
            rows.add(row);
        }
        return rows;
    }

    private List<OnlineUserExportRow> toOnlineUserRows(List<OnlineUserFacade.OnlineUserInfo> users) {
        if (users == null || users.isEmpty()) {
            return List.of();
        }
        List<OnlineUserExportRow> rows = new ArrayList<>(users.size());
        for (OnlineUserFacade.OnlineUserInfo user : users) {
            OnlineUserExportRow row = new OnlineUserExportRow();
            row.setUserId(user.userId());
            row.setLoginName(user.loginName());
            row.setDeptName(user.deptName());
            row.setIpaddr(user.ipaddr());
            row.setLoginLocation(user.loginLocation());
            row.setBrowser(user.browser());
            row.setOs(user.os());
            row.setStatusText(ExportLabelHelper.onlineStatus(user.status()));
            row.setLoginTime(user.loginTime());
            row.setLastAccessTime(user.lastAccessTime());
            rows.add(row);
        }
        return rows;
    }
}
