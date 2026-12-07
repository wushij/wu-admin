package com.admin.server.testsupport;

import com.admin.server.platform.iam.infrastructure.persistence.po.DeptDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.MenuDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.RoleDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.RoleMenuDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserRoleDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;

/**
 * 单元测试公共数据构造。
 */
public final class ServiceTestFixtures {

    private ServiceTestFixtures() {
    }

    public static UserDO user(long id, String username, int status) {
        UserDO user = new UserDO();
        user.setId(id);
        user.setUsername(username);
        user.setNickname(username);
        user.setStatus(status);
        user.setPassword("$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2");
        return user;
    }

    public static UserRoleDO userRole(long userId, long roleId) {
        UserRoleDO link = new UserRoleDO();
        link.setUserId(userId);
        link.setRoleId(roleId);
        return link;
    }

    public static RoleMenuDO roleMenu(long roleId, long menuId) {
        RoleMenuDO link = new RoleMenuDO();
        link.setRoleId(roleId);
        link.setMenuId(menuId);
        return link;
    }

    public static RoleDO role(long id, String code) {
        RoleDO role = new RoleDO();
        role.setId(id);
        role.setCode(code);
        role.setStatus(1);
        return role;
    }

    public static MenuDO menu(long id, long parentId, int status, String permission) {
        MenuDO menu = new MenuDO();
        menu.setId(id);
        menu.setParentId(parentId);
        menu.setStatus(status);
        menu.setPermission(permission);
        menu.setSort((int) id);
        return menu;
    }

    /** 带名称与类型的菜单（type 1目录/2菜单/3按钮），用于菜单知识生成测试 */
    public static MenuDO menu(long id, long parentId, int status, int type, String name) {
        MenuDO menu = new MenuDO();
        menu.setId(id);
        menu.setParentId(parentId);
        menu.setStatus(status);
        menu.setType(type);
        menu.setName(name);
        menu.setSort((int) id);
        return menu;
    }

    public static DeptDO dept(long id, long parentId, String name) {
        DeptDO dept = new DeptDO();
        dept.setId(id);
        dept.setParentId(parentId);
        dept.setName(name);
        dept.setStatus(1);
        dept.setSort((int) id);
        dept.setAncestors(parentId == 0L ? "0" : "0," + parentId);
        return dept;
    }

}
