package com.admin.server.business.workorder.interfaces.controller;

import com.admin.server.business.workorder.application.command.TicketCommentAppService;
import com.admin.server.business.workorder.application.command.TicketCreateAppService;
import com.admin.server.business.workorder.application.command.TicketDeleteAppService;
import com.admin.server.business.workorder.application.command.TicketTransitionAppService;
import com.admin.server.business.workorder.application.command.TicketUpdateAppService;
import com.admin.server.business.workorder.application.dto.AttachmentDownload;
import com.admin.server.business.workorder.application.dto.AttachmentUploadData;
import com.admin.server.business.workorder.application.dto.view.TicketAttachmentView;
import com.admin.server.business.workorder.application.dto.view.TicketCommentView;
import com.admin.server.business.workorder.application.dto.view.TicketView;
import com.admin.server.business.workorder.application.dto.view.UserOptionView;
import com.admin.server.business.workorder.application.query.TicketQueryService;
import com.admin.server.business.workorder.interfaces.assembler.TicketInterfaceAssembler;
import com.admin.server.business.workorder.interfaces.dto.command.TicketCommentCreateCommand;
import com.admin.server.business.workorder.interfaces.dto.command.TicketCreateCommand;
import com.admin.server.business.workorder.interfaces.dto.command.TicketTransitionCommand;
import com.admin.server.business.workorder.interfaces.dto.command.TicketUpdateCommand;
import com.admin.server.business.workorder.interfaces.dto.query.TicketPageQuery;
import com.admin.server.business.workorder.interfaces.vo.AssigneeOptionVO;
import com.admin.server.business.workorder.interfaces.vo.TicketAttachmentVO;
import com.admin.server.business.workorder.interfaces.vo.TicketCommentVO;
import com.admin.server.business.workorder.interfaces.vo.TicketRespVO;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.framework.security.api.RequirePermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 工单接口层。
 *
 * <p>URL 与权限注解与旧实现完全一致，前端零改动；内部实现已切换到
 * {@code application} 用例与领域聚合。</p>
 */
@Tag(name = "工单管理")
@RestController
@RequestMapping("/system/ticket")
public class TicketController {

    private final TicketQueryService queryService;
    private final TicketCreateAppService createAppService;
    private final TicketUpdateAppService updateAppService;
    private final TicketTransitionAppService transitionAppService;
    private final TicketDeleteAppService deleteAppService;
    private final TicketCommentAppService commentAppService;
    private final TicketInterfaceAssembler assembler;

    public TicketController(TicketQueryService queryService,
                            TicketCreateAppService createAppService,
                            TicketUpdateAppService updateAppService,
                            TicketTransitionAppService transitionAppService,
                            TicketDeleteAppService deleteAppService,
                            TicketCommentAppService commentAppService,
                            TicketInterfaceAssembler assembler) {
        this.queryService = queryService;
        this.createAppService = createAppService;
        this.updateAppService = updateAppService;
        this.transitionAppService = transitionAppService;
        this.deleteAppService = deleteAppService;
        this.commentAppService = commentAppService;
        this.assembler = assembler;
    }

    @Operation(summary = "工单处理人选项")
    @GetMapping("/assignee-options")
    @RequirePermission(value = "system:ticket:list", type = RequirePermission.Type.READ)
    public CommonResult<List<AssigneeOptionVO>> assigneeOptions() {
        List<UserOptionView> views = queryService.listAssigneeOptions(assembler.currentActor());
        return CommonResult.success(BeanMappingUtils.copyListProperties(views, AssigneeOptionVO.class));
    }

    @Operation(summary = "工单分页")
    @GetMapping("/page")
    @RequirePermission(value = "system:ticket:list", type = RequirePermission.Type.READ)
    public CommonResult<PageResult<TicketRespVO>> page(PageParam pageParam, TicketPageQuery query) {
        PageResult<TicketView> page = queryService.page(
                assembler.toPageCriteria(pageParam, query), assembler.currentActor());
        return CommonResult.success(BeanMappingUtils.copyPageProperties(page, TicketRespVO.class));
    }

    @Operation(summary = "工单详情")
    @GetMapping("/get")
    @RequirePermission(value = "system:ticket:list", type = RequirePermission.Type.READ)
    public CommonResult<TicketRespVO> get(@RequestParam Long id) {
        TicketView view = queryService.getDetail(id, assembler.currentActor());
        return CommonResult.success(BeanMappingUtils.copyProperties(view, TicketRespVO.class));
    }

    @Log(title = "工单管理", businessType = Log.BusinessType.INSERT)
    @Operation(summary = "创建工单")
    @PostMapping("/create")
    @RequirePermission("system:ticket:create")
    public CommonResult<Long> create(@Validated @RequestBody TicketCreateCommand command) {
        return CommonResult.success(createAppService.createTicket(
                assembler.toCreateData(command), assembler.currentActor()));
    }

    @Log(title = "工单管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "更新工单")
    @PutMapping("/update")
    @RequirePermission("system:ticket:update")
    public CommonResult<Boolean> update(@Validated @RequestBody TicketUpdateCommand command) {
        updateAppService.updateTicket(assembler.toUpdateData(command), assembler.currentActor());
        return CommonResult.success(true);
    }

    @Log(title = "工单管理", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "删除工单")
    @DeleteMapping("/delete")
    @RequirePermission("system:ticket:delete")
    public CommonResult<Boolean> delete(@RequestParam Long id) {
        deleteAppService.delete(id, assembler.currentActor());
        return CommonResult.success(true);
    }

    @Operation(summary = "回收站分页")
    @GetMapping("/recycle/page")
    @RequirePermission(type = RequirePermission.Type.RECYCLE_READ)
    public CommonResult<PageResult<TicketRespVO>> recyclePage(PageParam pageParam, TicketPageQuery query) {
        PageResult<TicketView> page = queryService.recyclePage(
                assembler.toRecycleCriteria(pageParam, query));
        return CommonResult.success(BeanMappingUtils.copyPageProperties(page, TicketRespVO.class));
    }

    @Log(title = "工单管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "恢复工单")
    @PutMapping("/restore")
    @RequirePermission(value = "system:ticket:delete", type = RequirePermission.Type.RECYCLE_RESTORE)
    public CommonResult<Boolean> restore(@RequestParam Long id) {
        deleteAppService.restore(id, assembler.currentActor());
        return CommonResult.success(true);
    }

    @Log(title = "工单管理", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "彻底删除工单")
    @DeleteMapping("/delete-permanent")
    @RequirePermission(value = "system:ticket:delete", type = RequirePermission.Type.RECYCLE_DELETE)
    public CommonResult<Boolean> deletePermanent(@RequestParam Long id) {
        deleteAppService.deletePermanent(id, assembler.currentActor());
        return CommonResult.success(true);
    }

    @Log(title = "工单管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "流转工单状态")
    @PutMapping("/transition")
    @RequirePermission(value = "system:ticket:list", type = RequirePermission.Type.READ)
    public CommonResult<Boolean> transition(@Validated @RequestBody TicketTransitionCommand command) {
        transitionAppService.transitStatus(command.getId(), command.getStatus(), assembler.currentActor());
        return CommonResult.success(true);
    }

    @Operation(summary = "工单评论列表")
    @GetMapping("/comment/list")
    @RequirePermission(value = "system:ticket:list", type = RequirePermission.Type.READ)
    public CommonResult<List<TicketCommentVO>> commentList(@RequestParam Long ticketId) {
        List<TicketCommentView> views = queryService.listComments(ticketId, assembler.currentActor());
        return CommonResult.success(BeanMappingUtils.copyListProperties(views, TicketCommentVO.class));
    }

    @Log(title = "工单管理", businessType = Log.BusinessType.INSERT)
    @Operation(summary = "新增工单评论")
    @PostMapping("/comment/create")
    @RequirePermission("system:ticket:comment")
    public CommonResult<Long> createComment(@Validated @RequestBody TicketCommentCreateCommand command) {
        return CommonResult.success(commentAppService.createComment(
                command.getTicketId(), command.getContent(), assembler.currentActor()));
    }

    @Operation(summary = "工单附件列表")
    @GetMapping("/attachment/list")
    @RequirePermission(value = "system:ticket:list", type = RequirePermission.Type.READ)
    public CommonResult<List<TicketAttachmentVO>> attachmentList(@RequestParam Long ticketId) {
        List<TicketAttachmentView> views = queryService.listAttachments(ticketId, assembler.currentActor());
        return CommonResult.success(BeanMappingUtils.copyListProperties(views, TicketAttachmentVO.class));
    }

    @Log(title = "工单管理", businessType = Log.BusinessType.INSERT)
    @Operation(summary = "上传工单附件")
    @PostMapping(value = "/attachment/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequirePermission("system:ticket:comment")
    public CommonResult<Long> uploadAttachment(@RequestParam Long ticketId,
                                               @RequestPart("file") MultipartFile file) throws IOException {
        AttachmentUploadData data = new AttachmentUploadData(
                file.getOriginalFilename(),
                file.getInputStream(),
                file.getSize(),
                file.getContentType());
        return CommonResult.success(commentAppService.uploadAttachment(
                ticketId, data, assembler.currentActor()));
    }

    @Operation(summary = "下载工单附件")
    @GetMapping("/attachment/download/{id}")
    @RequirePermission(value = "system:ticket:list", type = RequirePermission.Type.READ)
    public ResponseEntity<InputStreamResource> downloadAttachment(@PathVariable Long id) {
        AttachmentDownload download = commentAppService.downloadAttachment(id, assembler.currentActor());
        String encodedName = URLEncoder.encode(download.fileName(), StandardCharsets.UTF_8)
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encodedName)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(new InputStreamResource(download.content()));
    }
}
