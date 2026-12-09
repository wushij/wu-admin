package com.admin.server.platform.iam.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.platform.iam.infrastructure.persistence.converter.DeptConvert;
import com.admin.server.platform.iam.interfaces.vo.DeptCreateReqVO;
import com.admin.server.platform.iam.interfaces.vo.DeptRespVO;
import com.admin.server.platform.iam.interfaces.vo.DeptUpdateReqVO;
import com.admin.server.platform.iam.infrastructure.persistence.po.DeptDO;
import com.admin.server.platform.iam.application.dept.DeptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Tag(name = "部门管理")
@Validated
@RestController
@RequestMapping("/system/dept")
@RequiredArgsConstructor
public class DeptController {

    private final DeptService deptService;

    @GetMapping("/tree")
    @Operation(summary = "部门树")
    @RequirePermission(value = "system:dept:list", type = RequirePermission.Type.READ)
    public CommonResult<List<DeptRespVO>> tree(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) Integer status) {
        List<DeptDO> list = deptService.tree(name, status);
        return CommonResult.success(DeptConvert.convertDeptList(list));
    }

    @GetMapping("/list")
    @Operation(summary = "部门扁平列表（表单下拉）")
    @RequirePermission(value = "system:dept:list", type = RequirePermission.Type.READ)
    public CommonResult<List<DeptRespVO>> list() {
        List<DeptDO> list = deptService.listAll();
        return CommonResult.success(DeptConvert.convertDeptList(list));
    }

    @GetMapping("/get")
    @Operation(summary = "部门详情")
    @RequirePermission("system:dept:query")
    public CommonResult<DeptRespVO> get(@RequestParam Long id) {
        DeptDO dept = deptService.getById(id);
        return CommonResult.success(DeptConvert.convertDept(dept));
    }

    @Log(title = "部门管理", businessType = Log.BusinessType.INSERT)
    @PostMapping("/create")
    @Operation(summary = "新增部门")
    @RequirePermission("system:dept:create")
    public CommonResult<Long> create(@Valid @RequestBody DeptCreateReqVO reqVO) {
        return CommonResult.success(deptService.create(reqVO));
    }

    @Log(title = "部门管理", businessType = Log.BusinessType.UPDATE)
    @PutMapping("/update")
    @Operation(summary = "修改部门")
    @RequirePermission("system:dept:update")
    public CommonResult<Boolean> update(@Valid @RequestBody DeptUpdateReqVO reqVO) {
        deptService.update(reqVO);
        return CommonResult.success(true);
    }

    @Log(title = "部门管理", businessType = Log.BusinessType.DELETE)
    @DeleteMapping("/delete")
    @Operation(summary = "删除部门")
    @RequirePermission("system:dept:delete")
    public CommonResult<Boolean> delete(@RequestParam Long id) {
        deptService.delete(id);
        return CommonResult.success(true);
    }

    @Log(title = "部门管理", businessType = Log.BusinessType.UPDATE)
    @PutMapping("/move")
    @Operation(summary = "拖拽移动部门")
    @RequirePermission("system:dept:update")
    public CommonResult<Boolean> move(
            @RequestParam Long id,
            @RequestParam Long parentId,
            @RequestParam(required = false) Integer sort) {
        deptService.move(id, parentId, sort);
        return CommonResult.success(true);
    }

    @PutMapping("/update-status")
    @Log(title = "部门管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "更新部门状态")
    @RequirePermission("system:dept:update")
    public CommonResult<Boolean> updateStatus(@RequestParam Long id, @RequestParam Integer status) {
        deptService.updateStatus(id, status);
        return CommonResult.success(true);
    }

    @GetMapping("/recycle/page")
    @Operation(summary = "部门回收站分页")
    @RequirePermission(type = RequirePermission.Type.RECYCLE_READ)
    public CommonResult<PageResult<DeptRespVO>> recyclePage(PageParam pageParam,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) Integer status) {
        PageResult<DeptDO> page = deptService.recyclePage(pageParam, name, status);
        return CommonResult.success(PageResult.of(DeptConvert.convertDeptList(page.getList()), page.getTotal()));
    }

    @PutMapping("/restore")
    @Log(title = "部门管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "恢复部门")
    @RequirePermission(value = "system:dept:delete", type = RequirePermission.Type.RECYCLE_RESTORE)
    public CommonResult<Boolean> restore(@RequestParam Long id) {
        deptService.restore(id);
        return CommonResult.success(true);
    }

    @DeleteMapping("/delete-permanent")
    @Log(title = "部门管理", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "彻底删除部门")
    @RequirePermission(value = "system:dept:delete", type = RequirePermission.Type.RECYCLE_DELETE)
    public CommonResult<Boolean> deletePermanent(@RequestParam Long id) {
        deptService.deletePermanent(id);
        return CommonResult.success(true);
    }
}
