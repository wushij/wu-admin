package com.admin.server.platform.support.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.common.core.CommonResult;
import com.admin.server.platform.support.interfaces.vo.ServerInfoVO;
import com.admin.server.platform.support.application.monitor.ServerMonitorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "服务监控")
@RestController
@RequestMapping("/monitor/server")
@RequiredArgsConstructor
public class ServerMonitorController {

    private final ServerMonitorService serverMonitorService;

    @Operation(summary = "本机 CPU / 内存 / JVM / 磁盘信息")
    @GetMapping("/info")
    @RequirePermission("monitor:server:query")
    public CommonResult<ServerInfoVO> info() {
        return CommonResult.success(serverMonitorService.getInfo());
    }
}
