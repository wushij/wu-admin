package com.admin.server.platform.support.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.common.core.CommonResult;
import com.admin.server.framework.export.ExportFormat;
import com.admin.server.framework.export.ExportScope;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.platform.support.interfaces.vo.OnlineUserVO;
import com.admin.server.platform.support.application.export.ListExportService;
import com.admin.server.platform.support.application.monitor.OnlineUserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;

@Tag(name = "在线用户")
@RestController
@RequestMapping("/monitor/online")
@RequiredArgsConstructor
public class OnlineUserController {

    private final OnlineUserService onlineUserService;
    private final ListExportService listExportService;

    @Operation(summary = "在线用户列表")
    @GetMapping("/list")
    @RequirePermission("monitor:online:list")
    public CommonResult<List<OnlineUserVO>> list() {
        return CommonResult.success(onlineUserService.listOnlineUsers());
    }

    @Log(title = "在线用户", businessType = Log.BusinessType.EXPORT, isSaveResponseData = false)
    @Operation(summary = "导出在线用户")
    @GetMapping("/export")
    @RequirePermission("monitor:online:list")
    public void export(HttpServletResponse response,
                       @RequestParam(defaultValue = "xlsx") String format,
                       @RequestParam(defaultValue = "filtered") String scope,
                       @RequestParam(required = false) Integer pageNo,
                       @RequestParam(required = false) Integer pageSize) throws IOException {
        listExportService.exportOnlineUsers(response, ExportFormat.fromParam(format),
                ExportScope.fromParam(scope), pageNo, pageSize);
    }

    @Log(title = "在线用户", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "强退用户")
    @DeleteMapping("/{userId}")
    @RequirePermission("monitor:online:forceLogout")
    public CommonResult<Boolean> forceLogout(@PathVariable Long userId) {
        onlineUserService.forceLogout(userId);
        return CommonResult.success(true);
    }
}
