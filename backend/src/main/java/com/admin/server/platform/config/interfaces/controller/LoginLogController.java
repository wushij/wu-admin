package com.admin.server.platform.config.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.core.PageResult;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.platform.config.interfaces.vo.LoginLogVO;
import com.admin.server.platform.config.infrastructure.persistence.po.LoginLogDO;
import com.admin.server.platform.config.application.LoginLogService;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;

/**
 * 登录日志 Controller
 */
@Tag(name = "登录日志")
@RestController
@RequestMapping("/system/login-log")
@RequiredArgsConstructor
public class LoginLogController {

    private final LoginLogService loginLogService;

    @Operation(summary = "获取登录日志列表")
    @GetMapping("/list")
    @RequirePermission("system:loginLog:query")
    public CommonResult<PageResult<LoginLogVO>> list(@RequestParam(defaultValue = "1") Integer pageNo,
                                                     @RequestParam(defaultValue = "10") Integer pageSize,
                                                     @RequestParam(required = false) String username,
                                                     @RequestParam(required = false) String ipaddr,
                                                     @RequestParam(required = false) Integer status) {
        Page<LoginLogDO> page = loginLogService.getPage(pageNo, pageSize, username, ipaddr, status);
        return CommonResult.success(PageResult.of(
                BeanMappingUtils.copyListProperties(page.getRecords(), LoginLogVO.class), page.getTotal()));
    }

    @Log(title = "登录日志", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "删除登录日志")
    @DeleteMapping("/{id}")
    @RequirePermission("system:loginLog:delete")
    public CommonResult<Boolean> delete(@PathVariable Long id) {
        loginLogService.delete(id);
        return CommonResult.success(true);
    }

    @Log(title = "登录日志", businessType = Log.BusinessType.DELETE, isSaveRequestData = false)
    @Operation(summary = "清空登录日志")
    @DeleteMapping("/clear")
    @RequirePermission("system:loginLog:clear")
    public CommonResult<Boolean> clear() {
        loginLogService.clear();
        return CommonResult.success(true);
    }
}
