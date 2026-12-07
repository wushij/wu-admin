package com.admin.server.platform.support.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.core.PageResult;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.platform.support.interfaces.vo.ApiAccessLogVO;
import com.admin.server.framework.export.ExportFormat;
import com.admin.server.framework.export.ExportScope;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.platform.support.infrastructure.persistence.po.ApiAccessLogDO;
import com.admin.server.platform.support.application.export.ListExportService;
import com.admin.server.platform.support.application.monitor.ApiAccessLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

@Tag(name = "API 访问统计")
@RestController
@RequestMapping("/monitor/api-access")
@RequiredArgsConstructor
public class ApiAccessLogController {

    private final ApiAccessLogService apiAccessLogService;
    private final ListExportService listExportService;

    @Operation(summary = "分页查询 API 访问日志")
    @GetMapping("/page")
    @RequirePermission("monitor:apiAccess:query")
    public CommonResult<PageResult<ApiAccessLogVO>> page(
            @RequestParam(defaultValue = "1") Integer pageNo,
            @RequestParam(defaultValue = "20") Integer pageSize,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) String apiPath,
            @RequestParam(required = false) String method,
            @RequestParam(required = false) Integer success,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime) {
        return CommonResult.success(BeanMappingUtils.copyPageProperties(
                apiAccessLogService.page(pageNo, pageSize, userId, apiPath, method, success, startTime, endTime), ApiAccessLogVO.class));
    }

    @Log(title = "API访问统计", businessType = Log.BusinessType.EXPORT, isSaveResponseData = false)
    @Operation(summary = "导出 API 访问日志")
    @GetMapping("/export")
    @RequirePermission("monitor:apiAccess:query")
    public void export(HttpServletResponse response,
                       @RequestParam(defaultValue = "xlsx") String format,
                       @RequestParam(defaultValue = "filtered") String scope,
                       @RequestParam(required = false) Integer pageNo,
                       @RequestParam(required = false) Integer pageSize,
                       @RequestParam(required = false) Long userId,
                       @RequestParam(required = false) String apiPath,
                       @RequestParam(required = false) String method,
                       @RequestParam(required = false) Integer success,
                       @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime startTime,
                       @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime endTime)
            throws IOException {
        listExportService.exportApiAccess(response, ExportFormat.fromParam(format), ExportScope.fromParam(scope),
                pageNo, pageSize, userId, apiPath, method, success, startTime, endTime);
    }

    @Operation(summary = "获取统计数据")
    @GetMapping("/statistics")
    @RequirePermission("monitor:apiAccess:query")
    public CommonResult<Map<String, Object>> statistics(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate) {
        if (startDate == null) {
            startDate = LocalDate.now().minusDays(6);
        }
        if (endDate == null) {
            endDate = LocalDate.now();
        }
        return CommonResult.success(apiAccessLogService.getStatistics(startDate, endDate));
    }
}
