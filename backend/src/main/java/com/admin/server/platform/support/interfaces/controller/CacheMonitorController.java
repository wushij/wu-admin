package com.admin.server.platform.support.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.log.annotation.Log;
import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.common.core.CommonResult;
import com.admin.server.platform.support.interfaces.vo.CacheInfoVO;
import com.admin.server.platform.support.interfaces.vo.CacheKeysVO;
import com.admin.server.platform.support.interfaces.vo.CacheStatsVO;
import com.admin.server.platform.support.interfaces.vo.CacheValueVO;
import com.admin.server.platform.support.application.monitor.CacheMonitorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "缓存监控")
@RestController
@RequestMapping("/monitor/cache")
@RequiredArgsConstructor
public class CacheMonitorController {

    private final CacheMonitorService cacheMonitorService;

    @Operation(summary = "Redis 实时统计（图表）")
    @GetMapping("/stats")
    @RequirePermission("monitor:cache:query")
    public CommonResult<CacheStatsVO> stats() {
        return CommonResult.success(cacheMonitorService.getStats());
    }

    @Operation(summary = "Redis 服务信息")
    @GetMapping("/info")
    @RequirePermission("monitor:cache:query")
    public CommonResult<CacheInfoVO> info() {
        return CommonResult.success(cacheMonitorService.getInfo());
    }

    @Operation(summary = "扫描缓存键（SCAN，上限 500）")
    @GetMapping("/keys")
    @RequirePermission("monitor:cache:query")
    public CommonResult<CacheKeysVO> keys(
            @RequestParam(defaultValue = "*") String pattern,
            @RequestParam(defaultValue = "200") Integer limit) {
        return CommonResult.success(cacheMonitorService.scanKeys(pattern, limit));
    }

    @Operation(summary = "查看缓存键详情")
    @GetMapping("/value")
    @RequirePermission("monitor:cache:query")
    public CommonResult<CacheValueVO> value(@RequestParam String key) {
        return CommonResult.success(cacheMonitorService.getValue(key));
    }

    @Log(title = "缓存监控", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "删除缓存键")
    @DeleteMapping
    @RequirePermission("monitor:cache:delete")
    public CommonResult<Boolean> delete(@RequestParam String key) {
        cacheMonitorService.deleteKey(key);
        return CommonResult.success(true);
    }
}
