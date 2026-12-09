package com.admin.server.platform.security.infrastructure.client;

import com.admin.server.platform.iam.api.IdentityFacade;
import com.admin.server.platform.security.application.port.SecurityUserPort;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 安全风控用户信息端口实现（防腐层）。
 *
 * <p>只依赖 {@code platform/iam/api/IdentityFacade}，不接触 iam 的
 * {@code UserDO}/{@code UserMapper}。</p>
 */
@Component
public class SecurityUserClient implements SecurityUserPort {

    private final IdentityFacade identityFacade;

    public SecurityUserClient(IdentityFacade identityFacade) {
        this.identityFacade = identityFacade;
    }

    @Override
    public Map<Long, UserInfo> getUsers(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, IdentityFacade.UserInfo> users = identityFacade.getUsers(ids);
        if (users.isEmpty()) {
            return Map.of();
        }
        Map<Long, UserInfo> result = new HashMap<>();
        users.forEach((id, user) -> {
            if (user != null) {
                result.put(id, new UserInfo(user.id(), user.username(), user.nickname()));
            }
        });
        return result;
    }

    @Override
    public List<UserInfo> searchUsersByKeyword(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        List<IdentityFacade.UserInfo> matched = identityFacade.searchUsersByKeyword(keyword.trim());
        if (matched == null || matched.isEmpty()) {
            return List.of();
        }
        return matched.stream()
                .filter(u -> u != null && u.id() != null)
                .map(u -> new UserInfo(u.id(), u.username(), u.nickname()))
                .toList();
    }

    @Override
    public UserInfo findByUsername(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        String target = username.trim();
        List<IdentityFacade.UserInfo> candidates = identityFacade.listUsersByUsernamesOrNicknames(List.of(target));
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        for (IdentityFacade.UserInfo user : candidates) {
            if (user != null && user.id() != null && target.equalsIgnoreCase(user.username())) {
                return new UserInfo(user.id(), user.username(), user.nickname());
            }
        }
        return null;
    }
}
