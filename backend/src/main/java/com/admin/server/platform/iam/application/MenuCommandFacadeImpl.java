package com.admin.server.platform.iam.application;

import com.admin.server.platform.iam.api.MenuCommandFacade;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.MenuMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.RoleMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.RoleMenuMapper;
import com.admin.server.platform.iam.infrastructure.persistence.po.MenuDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.RoleDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.RoleMenuDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.springframework.stereotype.Service;

/**
 * 菜单写操作契约实现：供代码生成器等底座能力创建菜单并授权超级管理员。
 */
@Service
public class MenuCommandFacadeImpl implements MenuCommandFacade {

    private final MenuMapper menuMapper;
    private final RoleMapper roleMapper;
    private final RoleMenuMapper roleMenuMapper;

    public MenuCommandFacadeImpl(MenuMapper menuMapper,
                                 RoleMapper roleMapper,
                                 RoleMenuMapper roleMenuMapper) {
        this.menuMapper = menuMapper;
        this.roleMapper = roleMapper;
        this.roleMenuMapper = roleMenuMapper;
    }

    @Override
    public boolean menuPathExists(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        Long count = menuMapper.selectCount(new LambdaQueryWrapper<MenuDO>()
                .eq(MenuDO::getPath, path));
        return count != null && count > 0;
    }

    @Override
    public Long findMenuIdByPath(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        MenuDO menu = menuMapper.selectOne(new LambdaQueryWrapper<MenuDO>()
                .eq(MenuDO::getPath, path)
                .last("LIMIT 1"));
        return menu == null ? null : menu.getId();
    }

    @Override
    public Long createMenu(MenuSpec spec) {
        MenuDO menu = new MenuDO();
        menu.setParentId(spec.parentId());
        menu.setName(spec.name());
        menu.setType(spec.type());
        menu.setPath(spec.path());
        menu.setComponent(spec.component());
        menu.setPermission(spec.permission());
        menu.setIcon(spec.icon());
        menu.setSort(spec.sort());
        menu.setStatus(spec.status());
        menuMapper.insert(menu);
        return menu.getId();
    }

    @Override
    public void deleteMenuWithChildren(Long menuId) {
        if (menuId == null || menuId <= 0) {
            return;
        }
        menuMapper.delete(new LambdaQueryWrapper<MenuDO>().eq(MenuDO::getParentId, menuId));
        menuMapper.deleteById(menuId);
    }

    @Override
    public Long getRoleIdByCode(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) {
            return null;
        }
        RoleDO role = roleMapper.selectOne(new LambdaQueryWrapper<RoleDO>()
                .eq(RoleDO::getCode, roleCode)
                .last("LIMIT 1"));
        return role == null ? null : role.getId();
    }

    @Override
    public boolean roleMenuExists(Long roleId, Long menuId) {
        if (roleId == null || menuId == null) {
            return false;
        }
        Long count = roleMenuMapper.selectCount(new LambdaQueryWrapper<RoleMenuDO>()
                .eq(RoleMenuDO::getRoleId, roleId)
                .eq(RoleMenuDO::getMenuId, menuId));
        return count != null && count > 0;
    }

    @Override
    public void bindRoleMenu(Long roleId, Long menuId) {
        if (roleId == null || menuId == null) {
            return;
        }
        RoleMenuDO relation = new RoleMenuDO();
        relation.setRoleId(roleId);
        relation.setMenuId(menuId);
        roleMenuMapper.insert(relation);
    }
}
