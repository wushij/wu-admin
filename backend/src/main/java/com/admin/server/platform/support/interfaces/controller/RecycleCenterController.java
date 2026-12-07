package com.admin.server.platform.support.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.common.core.CommonResult;
import com.admin.server.platform.support.interfaces.vo.RecycleSummaryVO;
import com.admin.server.platform.support.application.recycle.RecycleCenterService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "回收中心")
@RestController
@RequestMapping("/system/recycle")
@RequiredArgsConstructor
public class RecycleCenterController {

    private final RecycleCenterService recycleCenterService;

    @Operation(summary = "回收站汇总统计")
    @GetMapping("/summary")
    @RequirePermission(type = RequirePermission.Type.RECYCLE_READ)
    public CommonResult<RecycleSummaryVO> summary() {
        return CommonResult.success(recycleCenterService.summary());
    }
}
