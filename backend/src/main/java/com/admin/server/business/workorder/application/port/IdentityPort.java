package com.admin.server.business.workorder.application.port;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 身份与权限端口。
 *
 * <p>由 {@code infrastructure/client/IdentityClient} 实现，过渡期调用旧 {@code modules/system}，
 * 迁移到 {@code platform/iam} 后只需更换 Client 内部实现，应用层无感知。</p>
 */
public interface IdentityPort {

    /**
     * 用户只读信息。
     */
    record UserInfo(Long id, String username, String nickname, Long deptId, boolean enabled) {
    }

    UserInfo getUser(Long userId);

    Map<Long, UserInfo> getUsers(Collection<Long> userIds);

    /** 全部启用用户，用于「全员公海」通知与处理人选项 */
    List<UserInfo> listEnabledUsers();

    boolean hasRole(Long userId, String roleCode);

    boolean hasPermission(Long userId, String permission);

    /** 展示名：昵称优先，回退登录名 */
    String displayName(Long userId);
}
