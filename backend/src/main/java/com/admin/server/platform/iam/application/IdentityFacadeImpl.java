package com.admin.server.platform.iam.application;

import com.admin.server.platform.iam.api.IdentityFacade;
import com.admin.server.platform.iam.application.permission.PermissionService;
import com.admin.server.platform.iam.application.user.UserQueryService;
import com.admin.server.platform.iam.application.user.dto.UserView;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 身份契约实现：把 iam 内部的 {@link UserView} 转换为纯数据 DTO 后对外提供。
 */
@Service
public class IdentityFacadeImpl implements IdentityFacade {

    private final UserQueryService userService;
    private final PermissionService permissionService;

    public IdentityFacadeImpl(UserQueryService userService, PermissionService permissionService) {
        this.userService = userService;
        this.permissionService = permissionService;
    }

    @Override
    public UserInfo getUser(Long userId) {
        if (userId == null || userId <= 0) {
            return null;
        }
        List<UserView> users = userService.getUserList(List.of(userId));
        if (users == null || users.isEmpty()) {
            return null;
        }
        return toInfo(users.get(0));
    }

    @Override
    public Map<Long, UserInfo> getUsers(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<UserView> users = userService.getUserList(userIds);
        Map<Long, UserInfo> result = new HashMap<>();
        if (users != null) {
            for (UserView user : users) {
                result.put(user.getId(), toInfo(user));
            }
        }
        return result;
    }

    @Override
    public List<UserInfo> listEnabledUsers() {
        List<UserView> users = userService.getEnabledUserList();
        if (users == null) {
            return List.of();
        }
        return users.stream().map(this::toInfo).toList();
    }

    @Override
    public UserInfo getUserForDisplay(Long userId) {
        if (userId == null || userId <= 0) {
            return null;
        }
        return toInfo(userService.getUserForDisplay(userId));
    }

    @Override
    public List<UserInfo> listUsersByDeptIds(Collection<Long> deptIds) {
        if (deptIds == null || deptIds.isEmpty()) {
            return List.of();
        }
        return toInfoList(userService.getUserListByDeptIds(deptIds));
    }

    @Override
    public List<UserInfo> searchUsersByKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        return toInfoList(userService.searchUsersByKeyword(keyword));
    }

    @Override
    public List<UserInfo> listUsersByUsernamesOrNicknames(Collection<String> names) {
        if (names == null || names.isEmpty()) {
            return List.of();
        }
        return toInfoList(userService.listUsersByUsernamesOrNicknames(names));
    }

    @Override
    public List<Long> getUserRoleIds(Long userId) {
        if (userId == null || userId <= 0) {
            return List.of();
        }
        return List.copyOf(userService.getRoleIds(userId));
    }

    @Override
    public boolean hasRole(Long userId, String roleCode) {
        return userId != null && userId > 0 && permissionService.hasRole(userId, roleCode);
    }

    @Override
    public boolean hasPermission(Long userId, String permission) {
        return userId != null && userId > 0 && permissionService.hasPermission(userId, permission);
    }

    private List<UserInfo> toInfoList(List<UserView> users) {
        if (users == null || users.isEmpty()) {
            return List.of();
        }
        return users.stream().map(this::toInfo).toList();
    }

    private UserInfo toInfo(UserView user) {
        if (user == null) {
            return null;
        }
        return new UserInfo(
                user.getId(),
                user.getUsername(),
                user.getNickname(),
                user.getAvatar(),
                user.getDeptId(),
                user.getStatus() != null && user.getStatus() == 1);
    }
}
