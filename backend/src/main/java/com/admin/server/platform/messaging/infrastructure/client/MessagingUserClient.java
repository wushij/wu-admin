package com.admin.server.platform.messaging.infrastructure.client;

import com.admin.server.platform.iam.api.IdentityFacade;
import com.admin.server.platform.messaging.application.port.MessagingUserPort;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 消息用户信息端口实现（防腐层）。
 *
 * <p>只依赖 {@code platform/iam/api/IdentityFacade}，不接触 iam 的
 * {@code UserDO}/{@code UserService}/{@code PermissionService}。</p>
 */
@Component
public class MessagingUserClient implements MessagingUserPort {

    private final IdentityFacade identityFacade;

    public MessagingUserClient(IdentityFacade identityFacade) {
        this.identityFacade = identityFacade;
    }

    @Override
    public UserInfo getUser(Long userId) {
        if (userId == null || userId <= 0) {
            return null;
        }
        return toInfo(identityFacade.getUserForDisplay(userId));
    }

    @Override
    public Map<Long, UserInfo> getUsers(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, IdentityFacade.UserInfo> users = identityFacade.getUsers(userIds);
        Map<Long, UserInfo> result = new HashMap<>();
        users.forEach((id, user) -> {
            if (user != null) {
                result.put(id, toInfo(user));
            }
        });
        return result;
    }

    @Override
    public List<UserInfo> listEnabledUsers() {
        return identityFacade.listEnabledUsers().stream()
                .filter(user -> user != null)
                .map(this::toInfo)
                .toList();
    }

    @Override
    public List<UserInfo> listUsersByDeptIds(Collection<Long> deptIds) {
        if (deptIds == null || deptIds.isEmpty()) {
            return List.of();
        }
        return identityFacade.listUsersByDeptIds(deptIds).stream()
                .filter(user -> user != null)
                .map(this::toInfo)
                .toList();
    }

    @Override
    public boolean hasRole(Long userId, String roleCode) {
        return userId != null && identityFacade.hasRole(userId, roleCode);
    }

    @Override
    public boolean hasPermission(Long userId, String permission) {
        return userId != null && identityFacade.hasPermission(userId, permission);
    }

    private UserInfo toInfo(IdentityFacade.UserInfo user) {
        if (user == null) {
            return null;
        }
        return new UserInfo(
                user.id(),
                user.username(),
                user.nickname(),
                user.avatar(),
                user.deptId(),
                user.enabled());
    }
}
