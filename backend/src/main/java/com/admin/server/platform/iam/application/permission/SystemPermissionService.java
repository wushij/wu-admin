package com.admin.server.platform.iam.application.permission;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.security.api.PermissionApi;
import com.admin.server.framework.security.core.service.SecurityUtils;
import com.admin.server.platform.iam.application.permission.PermissionService;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

/**
 * 权限校验（实现 {@link PermissionApi}，由 {@code @RequirePermission} 切面调用）
 */
@Service("ss")
@RequiredArgsConstructor
public class SystemPermissionService implements PermissionApi {

    private final PermissionService permissionService;

    @Override
    public boolean hasPermission(String permission) {
        Long userId = SecurityUtils.getLoginUserId();
        if (userId == null) {
            return false;
        }
        if (permissionService.hasRole(userId, "super_admin")) {
            return true;
        }
        return permissionService.hasPermission(userId, permission);
    }

    @Override
    public boolean hasRead(String permission) {
        if (hasPermission(permission)) {
            return true;
        }
        // 工作台：前端固定路由，凡已登录用户均可查看统计（无需单独菜单权限）
        if ("dashboard:stats:view".equals(permission)) {
            return SecurityUtils.getLoginUserId() != null;
        }
        if (permission != null && permission.endsWith(":list")) {
            String prefix = permission.substring(0, permission.length() - 5);
            if (hasPermission(prefix + ":query") || hasPermission(prefix + ":upload")) {
                return true;
            }
            // 用户管理页岗位下拉：有用户读/写权限即可拉取启用岗位列表
            if ("system:post".equals(prefix)) {
                return hasPermission("system:user:query")
                        || hasPermission("system:user:create")
                        || hasPermission("system:user:update");
            }
        }
        return false;
    }

    @Override
    public boolean hasRecycleRead() {
        return hasRead("system:recycle:list");
    }

    @Override
    public boolean hasRecycleRestore(String moduleDeletePerm) {
        if (hasPermission("system:recycle:restore")) {
            return true;
        }
        return hasPermission(moduleDeletePerm);
    }

    @Override
    public boolean hasRecycleDelete(String moduleDeletePerm) {
        if (hasPermission("system:recycle:delete")) {
            return true;
        }
        return hasPermission(moduleDeletePerm);
    }

    @Override
    public boolean hasRole(String role) {
        Long userId = SecurityUtils.getLoginUserId();
        if (userId == null) {
            return false;
        }
        return permissionService.hasRole(userId, role);
    }
}
