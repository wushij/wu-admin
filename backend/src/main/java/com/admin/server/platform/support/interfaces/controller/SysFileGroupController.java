package com.admin.server.platform.support.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.common.core.CommonResult;
import com.admin.server.platform.support.infrastructure.persistence.po.SysFileGroupDO;
import com.admin.server.platform.support.interfaces.vo.SysFileGroupCreateReqVO;
import com.admin.server.platform.support.interfaces.vo.SysFileGroupUpdateReqVO;
import com.admin.server.platform.support.application.file.SysFileGroupService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import java.util.Map;

@Tag(name = "文件分组")
@Validated
@RestController
@RequestMapping("/system/file-group")
@RequiredArgsConstructor
public class SysFileGroupController {

    private final SysFileGroupService fileGroupService;

    @GetMapping("/list")
    @RequirePermission(value = "sys:file:list", type = RequirePermission.Type.READ)
    public CommonResult<Map<String, Object>> list(
            @RequestParam(required = false) String fileCategory) {
        return CommonResult.success(fileGroupService.listWithUngroupedCount(fileCategory));
    }

    @Log(title = "文件分组", businessType = Log.BusinessType.INSERT)
    @PostMapping
    @RequirePermission("sys:file:upload")
    public CommonResult<Boolean> create(@Valid @RequestBody SysFileGroupCreateReqVO reqVO) {
        fileGroupService.create(reqVO);
        return CommonResult.success(true);
    }

    @Log(title = "文件分组", businessType = Log.BusinessType.UPDATE)
    @PutMapping
    @RequirePermission("sys:file:upload")
    public CommonResult<Boolean> update(@Valid @RequestBody SysFileGroupUpdateReqVO reqVO) {
        fileGroupService.update(reqVO);
        return CommonResult.success(true);
    }

    @Log(title = "文件分组", businessType = Log.BusinessType.DELETE)
    @DeleteMapping("/{id}")
    @RequirePermission("sys:file:delete")
    public CommonResult<Boolean> delete(@PathVariable Long id) {
        fileGroupService.delete(id);
        return CommonResult.success(true);
    }
}
