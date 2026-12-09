package com.admin.server.platform.iam.interfaces.controller;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.RequirePermission;
import com.admin.server.framework.log.annotation.Log;
import com.admin.server.common.core.CommonResult;
import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.common.util.BeanMappingUtils;
import com.admin.server.platform.iam.interfaces.vo.MenuVO;
import com.admin.server.platform.iam.interfaces.vo.MenuCreateReqVO;
import com.admin.server.platform.iam.interfaces.vo.MenuUpdateReqVO;
import com.admin.server.platform.iam.infrastructure.persistence.po.MenuDO;
import com.admin.server.platform.iam.application.menu.MenuService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;
import jakarta.annotation.Resource;
import java.util.List;

@Tag(name = "菜单管理")
@RestController
@RequestMapping("/system/menu")
@RequiredArgsConstructor
public class MenuController {

    private final MenuService menuService;

    @Operation(summary = "获取菜单树（管理页）")
    @GetMapping("/list")
    @RequirePermission(value = "system:menu:list", type = RequirePermission.Type.READ)
    public CommonResult<List<MenuVO>> list(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Integer type) {
        return CommonResult.success(toVOList(menuService.listTree(name, status, type)));
    }

    @Operation(summary = "获取菜单全量列表（角色分配等，扁平）")
    @GetMapping("/simple-list")
    @RequirePermission(value = "system:menu:list", type = RequirePermission.Type.READ)
    public CommonResult<List<MenuVO>> simpleList() {
        return CommonResult.success(toVOList(menuService.listSimple()));
    }

    @Operation(summary = "获取菜单详情")
    @GetMapping("/get")
    @RequirePermission("system:menu:query")
    public CommonResult<MenuVO> get(@RequestParam Long id) {
        return CommonResult.success(toVO(menuService.getMenu(id)));
    }

    @Log(title = "菜单管理", businessType = Log.BusinessType.INSERT)
    @Operation(summary = "新增菜单")
    @PostMapping("/create")
    @RequirePermission("system:menu:create")
    public CommonResult<Long> create(@RequestBody MenuCreateReqVO reqVO) {
        return CommonResult.success(menuService.createMenu(reqVO));
    }

    @Log(title = "菜单管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "修改菜单")
    @PutMapping("/update")
    @RequirePermission("system:menu:update")
    public CommonResult<Boolean> update(@RequestBody MenuUpdateReqVO reqVO) {
        menuService.updateMenu(reqVO);
        return CommonResult.success(true);
    }

    @Log(title = "菜单管理", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "删除菜单")
    @DeleteMapping("/delete")
    @RequirePermission("system:menu:delete")
    public CommonResult<Boolean> delete(@RequestParam Long id) {
        menuService.deleteMenu(id);
        return CommonResult.success(true);
    }

    @Operation(summary = "菜单回收站分页")
    @GetMapping("/recycle/page")
    @RequirePermission(type = RequirePermission.Type.RECYCLE_READ)
    public CommonResult<PageResult<MenuVO>> recyclePage(PageParam pageParam,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) Integer status) {
        return CommonResult.success(BeanMappingUtils.copyPageProperties(
                menuService.recyclePage(pageParam, name, status), MenuVO.class));
    }

    @Log(title = "菜单管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "恢复菜单")
    @PutMapping("/restore")
    @RequirePermission(value = "system:menu:delete", type = RequirePermission.Type.RECYCLE_RESTORE)
    public CommonResult<Boolean> restore(@RequestParam Long id) {
        menuService.restoreMenu(id);
        return CommonResult.success(true);
    }

    @Log(title = "菜单管理", businessType = Log.BusinessType.DELETE)
    @Operation(summary = "彻底删除菜单")
    @DeleteMapping("/delete-permanent")
    @RequirePermission(value = "system:menu:delete", type = RequirePermission.Type.RECYCLE_DELETE)
    public CommonResult<Boolean> deletePermanent(@RequestParam Long id) {
        menuService.deletePermanent(id);
        return CommonResult.success(true);
    }

    @Log(title = "菜单管理", businessType = Log.BusinessType.UPDATE)
    @Operation(summary = "更新菜单状态")
    @PutMapping("/update-status")
    @RequirePermission("system:menu:update")
    public CommonResult<Boolean> updateStatus(@RequestParam Long id, @RequestParam Integer status) {
        menuService.updateStatus(id, status);
        return CommonResult.success(true);
    }

    private java.util.List<MenuVO> toVOList(java.util.List<MenuDO> menus) {
        if (menus == null || menus.isEmpty()) {
            return java.util.List.of();
        }
        return menus.stream().map(this::toVO).toList();
    }

    private MenuVO toVO(MenuDO menu) {
        MenuVO vo = BeanMappingUtils.copyProperties(menu, MenuVO.class);
        if (vo != null && menu.getChildren() != null && !menu.getChildren().isEmpty()) {
            vo.setChildren(toVOList(menu.getChildren()));
        }
        return vo;
    }
}
