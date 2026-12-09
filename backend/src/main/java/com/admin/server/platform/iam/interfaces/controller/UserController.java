package com.admin.server.platform.iam.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.platform.iam.interfaces.vo.AssignRoleReqVO;
import com.admin.server.platform.iam.interfaces.vo.ResetUserPasswordReqVO;
import com.admin.server.platform.iam.interfaces.vo.UserCreateReqVO;
import com.admin.server.platform.iam.interfaces.vo.UserRespVO;
import com.admin.server.platform.iam.interfaces.vo.UserUpdateReqVO;
import com.admin.server.platform.iam.application.user.dto.UserView;
import com.admin.server.platform.iam.application.user.UserCommandService;
import com.admin.server.platform.iam.application.user.UserQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;
import java.util.List;
import java.util.Set;

@Tag(name = "用户管理")
@RestController
@RequestMapping("/system/user")
@RequiredArgsConstructor
public class UserController {

    private final UserQueryService userQueryService;

    private final UserCommandService userCommandService;

    @Operation(summary = "获取用户列表")
    @GetMapping("/list")
    @RequirePermission(value = "system:user:list", type = RequirePermission.Type.READ)
    public CommonResult<List<UserRespVO>> list() {
        List<UserView> list = userQueryService.listAll();
        return CommonResult.success(BeanMappingUtils.copyListProperties(list, UserRespVO.class));
    }

    @Operation(summary = "获取用户分页")
    @GetMapping("/page")
    @RequirePermission(value = "system:user:list", type = RequirePermission.Type.READ)
    public CommonResult<PageResult<UserRespVO>> page(PageParam pageParam,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String mobile,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Long deptId,
            @RequestParam(required = false) Long postId,
            @RequestParam(required = false) Boolean loginLocked) {
        PageResult<UserView> page = userQueryService.page(pageParam, keyword, username, mobile, status, deptId, postId, loginLocked);
        return CommonResult.success(BeanMappingUtils.copyPageProperties(page, UserRespVO.class));
    }

    @Operation(summary = "获取用户详情")
    @GetMapping("/get")
    @RequirePermission("system:user:query")
    public CommonResult<UserRespVO> get(@RequestParam Long id) {
        UserView user = userQueryService.getDetail(id);
        return CommonResult.success(BeanMappingUtils.copyProperties(user, UserRespVO.class));
    }

    @Log(title = "用户管理", businessType = Log.BusinessType.INSERT, isSaveRequestData = false)
    @Operation(summary = "新增用户")
    @PostMapping("/create")
    @RequirePermission("system:user:create")
    public CommonResult<Long> create(@Validated @RequestBody UserCreateReqVO reqVO) {
        return CommonResult.success(userCommandService.createUser(reqVO));
    }

    @Log(title = "用户管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "修改用户")
    @PutMapping("/update")
    @RequirePermission("system:user:update")
    public CommonResult<Boolean> update(@Validated @RequestBody UserUpdateReqVO reqVO) {
        userCommandService.updateUser(reqVO);
        return CommonResult.success(true);
    }

    @Log(title = "用户管理", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "删除用户")
    @DeleteMapping("/delete")
    @RequirePermission("system:user:delete")
    public CommonResult<Boolean> delete(@RequestParam Long id) {
        userCommandService.deleteUser(id);
        return CommonResult.success(true);
    }

    @Operation(summary = "用户回收站分页")
    @GetMapping("/recycle/page")
    @RequirePermission(type = RequirePermission.Type.RECYCLE_READ)
    public CommonResult<PageResult<UserRespVO>> recyclePage(PageParam pageParam,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String mobile,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Long deptId) {
        PageResult<UserView> page = userQueryService.recyclePage(pageParam, username, mobile, status, deptId);
        return CommonResult.success(BeanMappingUtils.copyPageProperties(page, UserRespVO.class));
    }

    @Log(title = "用户管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "恢复用户")
    @PutMapping("/restore")
    @RequirePermission(value = "system:user:delete", type = RequirePermission.Type.RECYCLE_RESTORE)
    public CommonResult<Boolean> restore(@RequestParam Long id) {
        userCommandService.restore(id);
        return CommonResult.success(true);
    }

    @Log(title = "用户管理", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "彻底删除用户")
    @DeleteMapping("/delete-permanent")
    @RequirePermission(value = "system:user:delete", type = RequirePermission.Type.RECYCLE_DELETE)
    public CommonResult<Boolean> deletePermanent(@RequestParam Long id) {
        userCommandService.deletePermanent(id);
        return CommonResult.success(true);
    }

    @Operation(summary = "获取用户角色列表")
    @GetMapping("/get-role-ids")
    @RequirePermission("system:user:query")
    public CommonResult<Set<Long>> getRoleIds(@RequestParam Long userId) {
        return CommonResult.success(userQueryService.getRoleIds(userId));
    }

    @Log(title = "用户管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "分配用户角色")
    @PostMapping("/assign-role")
    @RequirePermission("system:user:update")
    public CommonResult<Boolean> assignRole(@Validated @RequestBody AssignRoleReqVO reqVO) {
        userCommandService.assignRole(reqVO);
        return CommonResult.success(true);
    }

    @Log(title = "用户管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "更新用户状态")
    @PutMapping("/update-status")
    @RequirePermission("system:user:update")
    public CommonResult<Boolean> updateStatus(@RequestParam Long id, @RequestParam Integer status) {
        userCommandService.updateStatus(id, status);
        return CommonResult.success(true);
    }

    @Operation(summary = "重置用户密码")
    @Log(title = "用户管理", businessType = Log.BusinessType.UPDATE, isSaveRequestData = false, isSaveResponseData = false)
    @PutMapping("/reset-password")
    @RequirePermission("system:user:update")
    public CommonResult<Boolean> resetPassword(@Validated @RequestBody ResetUserPasswordReqVO reqVO) {
        userCommandService.resetPassword(reqVO.getId(), reqVO.getPassword());
        return CommonResult.success(true);
    }

    @Log(title = "用户管理", businessType = Log.BusinessType.UPDATE, isSaveRequestData = false)
    @Operation(summary = "解除登录失败锁定")
    @PutMapping("/unlock-login")
    @RequirePermission("system:user:update")
    public CommonResult<Boolean> unlockLogin(@RequestParam Long id) {
        userCommandService.unlockLogin(id);
        return CommonResult.success(true);
    }

    @Log(title = "用户管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "踢用户下线")
    @DeleteMapping("/kick-out")
    @RequirePermission("system:user:update")
    public CommonResult<Boolean> kickOut(@RequestParam Long id) {
        userCommandService.kickOut(id);
        return CommonResult.success(true);
    }
}
