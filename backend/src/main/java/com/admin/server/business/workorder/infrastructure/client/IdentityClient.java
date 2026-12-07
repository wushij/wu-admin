package com.admin.server.business.workorder.infrastructure.client;

import com.admin.server.business.workorder.application.port.IdentityPort;
import com.admin.server.common.util.UserDisplayNames;
import com.admin.server.platform.iam.api.IdentityFacade;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 身份端口实现（防腐层）。
 *
 * <p>只依赖 {@link IdentityFacade} 纯数据契约，不接触 iam 的 DO、Mapper 或 Service 实现。</p>
 */
@Component
public class IdentityClient implements IdentityPort {

    private final IdentityFacade identityFacade;

    public IdentityClient(IdentityFacade identityFacade) {
        this.identityFacade = identityFacade;
    }

    @Override
    public UserInfo getUser(Long userId) {
        return toInfo(identityFacade.getUser(userId));
    }

    @Override
    public Map<Long, UserInfo> getUsers(Collection<Long> userIds) {
        return identityFacade.getUsers(userIds).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> toInfo(e.getValue())));
    }

    @Override
    public List<UserInfo> listEnabledUsers() {
        return identityFacade.listEnabledUsers().stream().map(this::toInfo).toList();
    }

    @Override
    public boolean hasRole(Long userId, String roleCode) {
        return identityFacade.hasRole(userId, roleCode);
    }

    @Override
    public boolean hasPermission(Long userId, String permission) {
        return identityFacade.hasPermission(userId, permission);
    }

    @Override
    public String displayName(Long userId) {
        UserInfo user = getUser(userId);
        return user == null ? "-" : UserDisplayNames.of(user.nickname(), user.username());
    }

    private UserInfo toInfo(IdentityFacade.UserInfo user) {
        if (user == null) {
            return null;
        }
        return new UserInfo(user.id(), user.username(), user.nickname(), user.deptId(), user.enabled());
    }
}
