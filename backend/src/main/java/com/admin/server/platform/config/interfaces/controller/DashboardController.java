package com.admin.server.platform.config.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.common.core.CommonResult;
import com.admin.server.platform.config.application.dashboard.vo.RecentLoginVO;
import com.admin.server.platform.config.application.dashboard.DashboardService;
import cn.dev33.satoken.stp.StpUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import java.util.List;
import java.util.Map;

@Tag(name = "工作台统计")
@RestController
@RequestMapping("/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @Operation(summary = "工作台统计数据")
    @GetMapping("/stats")
    @RequirePermission(value = "dashboard:stats:view", type = RequirePermission.Type.READ)
    public CommonResult<Map<String, Object>> getStats() {
        Long loginUserId = StpUtil.isLogin() ? StpUtil.getLoginIdAsLong() : null;
        return CommonResult.success(dashboardService.getStats(loginUserId));
    }

    @Operation(summary = "最近登录记录")
    @GetMapping("/recent-logins")
    @RequirePermission(value = "dashboard:stats:view", type = RequirePermission.Type.READ)
    public CommonResult<List<RecentLoginVO>> recentLogins() {
        return CommonResult.success(dashboardService.getRecentLogins());
    }

    @Operation(summary = "记录工作台访问")
    @GetMapping("/visit")
    @RequirePermission(value = "dashboard:stats:view", type = RequirePermission.Type.READ)
    public CommonResult<Void> recordVisit() {
        Long loginUserId = StpUtil.isLogin() ? StpUtil.getLoginIdAsLong() : null;
        dashboardService.recordVisit(loginUserId);
        return CommonResult.success(null);
    }
}
