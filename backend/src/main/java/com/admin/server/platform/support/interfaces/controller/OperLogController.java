package com.admin.server.platform.support.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.core.PageResult;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.platform.support.interfaces.vo.OperLogVO;
import com.admin.server.platform.support.interfaces.vo.OperLogAnchorVO;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.platform.support.infrastructure.persistence.po.OperLogDO;
import com.admin.server.platform.support.application.operlog.OperLogService;
import com.admin.server.platform.support.application.operlog.LogAnchorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;

import java.util.LinkedHashMap;
import java.util.Map;

@Tag(name = "操作日志")
@RestController
@RequestMapping("/system/oper-log")
@RequiredArgsConstructor
public class OperLogController {

    private final OperLogService operLogService;

    private final LogAnchorService logAnchorService;

    @GetMapping("/page")
    @Operation(summary = "操作日志分页")
    @RequirePermission("system:operLog:query")
    public CommonResult<PageResult<OperLogVO>> page(
            @RequestParam(defaultValue = "1") Integer pageNo,
            @RequestParam(defaultValue = "10") Integer pageSize,
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String operName,
            @RequestParam(required = false) Integer status) {
        return CommonResult.success(BeanMappingUtils.copyPageProperties(
                operLogService.page(pageNo, pageSize, title, operName, status), OperLogVO.class));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "删除操作日志")
    @RequirePermission("system:operLog:delete")
    @Log(title = "操作日志", businessType = Log.BusinessType.DELETE)
    public CommonResult<Boolean> delete(@PathVariable Long id) {
        operLogService.delete(id);
        return CommonResult.success(true);
    }

    @DeleteMapping("/clean")
    @Operation(summary = "清空操作日志")
    @RequirePermission("system:operLog:clear")
    @Log(title = "操作日志", businessType = Log.BusinessType.DELETE)
    public CommonResult<Boolean> clean() {
        operLogService.clean();
        return CommonResult.success(true);
    }

    @GetMapping("/anchors/page")
    @Operation(summary = "操作日志 SM2 链锚分页")
    @RequirePermission("system:operLog:query")
    public CommonResult<PageResult<OperLogAnchorVO>> anchorPage(
            @RequestParam(defaultValue = "1") Integer pageNo,
            @RequestParam(defaultValue = "10") Integer pageSize) {
        return CommonResult.success(BeanMappingUtils.copyPageProperties(
                logAnchorService.page(pageNo, pageSize), OperLogAnchorVO.class));
    }

    @PostMapping("/anchors/seal")
    @Operation(summary = "手动封存操作日志 SM2 链锚")
    @RequirePermission("system:operLog:clear")
    @Log(title = "操作日志链锚", businessType = Log.BusinessType.OTHER)
    public CommonResult<OperLogAnchorVO> sealAnchor() {
        var anchor = logAnchorService.sealLatest(3);
        if (anchor == null) {
            return CommonResult.success(null);
        }
        return CommonResult.success(BeanMappingUtils.copyProperties(anchor, OperLogAnchorVO.class));
    }

    @GetMapping("/anchors/{id}/verify")
    @Operation(summary = "校验操作日志链锚（SM2 验签 + 哈希链）")
    @RequirePermission("system:operLog:query")
    public CommonResult<Map<String, Object>> verifyAnchor(@PathVariable Long id) {
        LogAnchorService.AnchorVerifyResult result = logAnchorService.verify(id);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("signatureValid", result.signatureValid());
        data.put("chainValid", result.chainValid());
        data.put("passed", result.passed());
        data.put("message", result.message());
        return CommonResult.success(data);
    }
}
