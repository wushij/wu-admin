package com.admin.server.business.workorder.interfaces.controller;

import com.admin.server.business.workorder.application.command.ApprovalAuditAppService;
import com.admin.server.business.workorder.application.command.ApprovalDeleteAppService;
import com.admin.server.business.workorder.application.command.ApprovalSubmitAppService;
import com.admin.server.business.workorder.application.dto.ApprovalCreateData;
import com.admin.server.business.workorder.application.dto.ApprovalPageCriteria;
import com.admin.server.business.workorder.application.dto.view.ApprovalFormView;
import com.admin.server.business.workorder.application.dto.view.ApprovalRecordView;
import com.admin.server.business.workorder.application.dto.view.UserOptionView;
import com.admin.server.business.workorder.application.query.ApprovalQueryService;
import com.admin.server.business.workorder.interfaces.assembler.TicketInterfaceAssembler;
import com.admin.server.business.workorder.interfaces.dto.command.ApprovalArchiveCommand;
import com.admin.server.business.workorder.interfaces.dto.command.ApprovalCreateCommand;
import com.admin.server.business.workorder.interfaces.dto.command.ApprovalDecisionCommand;
import com.admin.server.business.workorder.interfaces.dto.query.ApprovalPageQuery;
import com.admin.server.business.workorder.interfaces.vo.ApprovalApproverOptionVO;
import com.admin.server.business.workorder.interfaces.vo.ApprovalFormVO;
import com.admin.server.business.workorder.interfaces.vo.ApprovalRecordVO;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.shared.domain.exception.DomainException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 审批单接口层。
 *
 * <p>URL 与权限注解与旧实现一致，前端零改动。</p>
 */
@Tag(name = "审批管理")
@RestController
@RequestMapping("/system/approval")
public class ApprovalFormController {

    private final ApprovalQueryService queryService;
    private final ApprovalSubmitAppService submitAppService;
    private final ApprovalAuditAppService auditAppService;
    private final ApprovalDeleteAppService deleteAppService;
    private final TicketInterfaceAssembler assembler;

    public ApprovalFormController(ApprovalQueryService queryService,
                                  ApprovalSubmitAppService submitAppService,
                                  ApprovalAuditAppService auditAppService,
                                  ApprovalDeleteAppService deleteAppService,
                                  TicketInterfaceAssembler assembler) {
        this.queryService = queryService;
        this.submitAppService = submitAppService;
        this.auditAppService = auditAppService;
        this.deleteAppService = deleteAppService;
        this.assembler = assembler;
    }

    @Operation(summary = "审批单分页")
    @GetMapping("/page")
    @RequirePermission(value = "system:approval:list", type = RequirePermission.Type.READ)
    public CommonResult<PageResult<ApprovalFormVO>> page(PageParam pageParam, ApprovalPageQuery query) {
        PageResult<ApprovalFormView> page = queryService.page(
                toCriteria(pageParam, query), assembler.currentActor());
        return CommonResult.success(BeanMappingUtils.copyPageProperties(page, ApprovalFormVO.class));
    }

    @Operation(summary = "审批单详情")
    @GetMapping("/get")
    @RequirePermission(value = "system:approval:list", type = RequirePermission.Type.READ)
    public CommonResult<ApprovalFormVO> get(@RequestParam Long id) {
        ApprovalFormView view = queryService.get(id, assembler.currentActor());
        return CommonResult.success(BeanMappingUtils.copyProperties(view, ApprovalFormVO.class));
    }

    @Operation(summary = "审批流转记录")
    @GetMapping("/record/list")
    @RequirePermission(value = "system:approval:list", type = RequirePermission.Type.READ)
    public CommonResult<List<ApprovalRecordVO>> recordList(@RequestParam Long formId) {
        List<ApprovalRecordView> views = queryService.records(formId, assembler.currentActor());
        return CommonResult.success(BeanMappingUtils.copyListProperties(views, ApprovalRecordVO.class));
    }

    @Operation(summary = "审批人选项")
    @GetMapping("/approver-options")
    @RequirePermission("system:approval:create")
    public CommonResult<List<ApprovalApproverOptionVO>> approverOptions() {
        List<UserOptionView> views = queryService.listApproverOptions(assembler.currentActor());
        return CommonResult.success(BeanMappingUtils.copyListProperties(views, ApprovalApproverOptionVO.class));
    }

    @Log(title = "审批管理", businessType = Log.BusinessType.INSERT)
    @Operation(summary = "提交审批单")
    @PostMapping("/create")
    @RequirePermission("system:approval:create")
    public CommonResult<Long> create(@Validated @RequestBody ApprovalCreateCommand command) {
        return CommonResult.success(submitAppService.submit(new ApprovalCreateData(
                command.getFormType(),
                command.getTitle(),
                command.getContent(),
                command.getApproverUserId()), assembler.currentActor()));
    }

    @Log(title = "审批管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "审批")
    @PutMapping("/approve")
    @RequirePermission("system:approval:approve")
    public CommonResult<Boolean> approve(@Validated @RequestBody ApprovalDecisionCommand command) {
        boolean approved = parseApproved(command.getAction());
        auditAppService.decide(command.getId(), approved, command.getRemark(), assembler.currentActor());
        return CommonResult.success(true);
    }

    @Log(title = "审批管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "归档")
    @PutMapping("/archive")
    @RequirePermission("system:approval:archive")
    public CommonResult<Boolean> archive(@Validated @RequestBody ApprovalArchiveCommand command) {
        auditAppService.archive(command.getId(), command.getRemark(), assembler.currentActor());
        return CommonResult.success(true);
    }

    @Log(title = "审批管理", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "删除审批单")
    @DeleteMapping("/delete")
    @RequirePermission("system:approval:delete")
    public CommonResult<Boolean> delete(@RequestParam Long id) {
        deleteAppService.delete(id, assembler.currentActor());
        return CommonResult.success(true);
    }

    @Operation(summary = "回收站分页")
    @GetMapping("/recycle/page")
    @RequirePermission(type = RequirePermission.Type.RECYCLE_READ)
    public CommonResult<PageResult<ApprovalFormVO>> recyclePage(PageParam pageParam, ApprovalPageQuery query) {
        PageResult<ApprovalFormView> page = queryService.recyclePage(
                toCriteria(pageParam, query), assembler.currentActor());
        return CommonResult.success(BeanMappingUtils.copyPageProperties(page, ApprovalFormVO.class));
    }

    @Log(title = "审批管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "恢复审批单")
    @PutMapping("/restore")
    @RequirePermission(value = "system:approval:delete", type = RequirePermission.Type.RECYCLE_RESTORE)
    public CommonResult<Boolean> restore(@RequestParam Long id) {
        deleteAppService.restore(id, assembler.currentActor());
        return CommonResult.success(true);
    }

    @Log(title = "审批管理", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "彻底删除审批单")
    @DeleteMapping("/delete-permanent")
    @RequirePermission(value = "system:approval:delete", type = RequirePermission.Type.RECYCLE_DELETE)
    public CommonResult<Boolean> deletePermanent(@RequestParam Long id) {
        deleteAppService.deletePermanent(id, assembler.currentActor());
        return CommonResult.success(true);
    }

    private boolean parseApproved(String action) {
        if ("APPROVE".equals(action)) {
            return true;
        }
        if ("REJECT".equals(action)) {
            return false;
        }
        throw new DomainException(400, "审批动作非法");
    }

    private ApprovalPageCriteria toCriteria(PageParam pageParam, ApprovalPageQuery query) {
        return new ApprovalPageCriteria(
                pageParam == null ? 1 : pageParam.getPageNo(),
                pageParam == null ? 10 : pageParam.getPageSize(),
                query == null ? null : query.getTitle(),
                query == null ? null : query.getFormType(),
                query == null ? null : query.getStatus());
    }
}
