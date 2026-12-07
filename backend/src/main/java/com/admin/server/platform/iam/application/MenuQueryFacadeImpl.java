package com.admin.server.platform.iam.application;

import cn.hutool.core.util.StrUtil;
import com.admin.server.platform.iam.api.MenuQueryFacade;
import com.admin.server.platform.iam.api.VisibleMenuDTO;
import com.admin.server.platform.iam.infrastructure.persistence.po.MenuDO;
import com.admin.server.platform.iam.application.permission.PermissionService;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 菜单查询契约实现。
 *
 * <p>把 {@code PermissionService} 的权限过滤结果转成纯数据 DTO，
 * 消费方不再需要认识 {@code MenuDO} 的字段语义。</p>
 */
@Service
public class MenuQueryFacadeImpl implements MenuQueryFacade {

    private final PermissionService permissionService;

    public MenuQueryFacadeImpl(PermissionService permissionService) {
        this.permissionService = permissionService;
    }

    @Override
    public List<VisibleMenuDTO> listVisibleMenus(Long userId) {
        if (userId == null || userId <= 0) {
            return List.of();
        }
        List<MenuDO> menus = permissionService.getUserMenuList(userId);
        if (menus == null || menus.isEmpty()) {
            return List.of();
        }
        List<VisibleMenuDTO> visible = new ArrayList<>(menus.size());
        for (MenuDO menu : menus) {
            boolean isDirOrMenu = menu.getType() != null && menu.getType() != 3;
            boolean enabled = menu.getStatus() == null || menu.getStatus() == 1;
            if (isDirOrMenu && enabled && StrUtil.isNotBlank(menu.getName())) {
                visible.add(new VisibleMenuDTO(
                        menu.getId(), menu.getParentId(), menu.getName(), menu.getType()));
            }
        }
        return visible;
    }
}
