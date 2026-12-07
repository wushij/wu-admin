package com.admin.server.platform.messaging.application.port;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 消息上下文的用户信息端口。
 *
 * <p>公告与聊天需要展示用户昵称、判断权限，但用户与权限属于身份上下文。
 * 通过本端口隔离，消息上下文不直接依赖 {@code UserService}/{@code UserDO}。</p>
 */
public interface MessagingUserPort {

    record UserInfo(Long id, String username, String nickname, String avatar, Long deptId, boolean enabled) {

        // 兼容旧 UserDO 访问器，减少调用方改动
        public Long getId() {
            return id;
        }

        public String getUsername() {
            return username;
        }

        public String getNickname() {
            return nickname;
        }

        public String getAvatar() {
            return avatar;
        }

        public Long getDeptId() {
            return deptId;
        }

        public Integer getStatus() {
            return enabled ? 1 : 0;
        }
    }

    UserInfo getUser(Long userId);

    Map<Long, UserInfo> getUsers(Collection<Long> userIds);

    List<UserInfo> listEnabledUsers();

    List<UserInfo> listUsersByDeptIds(Collection<Long> deptIds);

    boolean hasRole(Long userId, String roleCode);

    boolean hasPermission(Long userId, String permission);
}
