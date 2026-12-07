package com.admin.server.platform.iam.api;

/**
 * 代码生成器等底座能力对菜单的写操作契约。
 *
 * <p>菜单属于 iam 的聚合，其他模块不得直接操作 {@code MenuMapper}/
 * {@code RoleMenuMapper}；需要建菜单时走本契约。</p>
 */
public interface MenuCommandFacade {

    record MenuSpec(Long parentId, String name, Integer type, String path, String component,
                    String permission, String icon, Integer sort, Integer status) {
    }

    boolean menuPathExists(String path);

    /** 按路径查菜单 ID（不存在返回 null） */
    Long findMenuIdByPath(String path);

    Long createMenu(MenuSpec spec);

    /** 删除菜单及其直接子菜单 */
    void deleteMenuWithChildren(Long menuId);

    Long getRoleIdByCode(String roleCode);

    boolean roleMenuExists(Long roleId, Long menuId);

    void bindRoleMenu(Long roleId, Long menuId);
}
