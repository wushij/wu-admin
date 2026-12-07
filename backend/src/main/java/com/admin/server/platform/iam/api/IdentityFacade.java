package com.admin.server.platform.iam.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 身份与权限契约（供兄弟上下文调用）。
 *
 * <p>调用方只依赖纯数据 DTO，不接触 {@code UserDO}、{@code RoleDO}
 * 或 iam 的 Mapper / Service 实现，保证底座内部结构可独立演进。</p>
 */
public interface IdentityFacade {

    /**
     * 用户只读信息。
     */
    record UserInfo(Long id, String username, String nickname, String avatar,
                    Long deptId, boolean enabled) {
    }

    UserInfo getUser(Long userId);

    Map<Long, UserInfo> getUsers(Collection<Long> userIds);

    /** 全部启用用户，用于「全员公海」通知与处理人选项 */
    List<UserInfo> listEnabledUsers();

    /**
     * 读取用户展示信息（昵称、头像、用户名），不受当前用户组织数据权限约束。
     *
     * <p>仅用于「把他人名字/头像展示给当前用户」的场景，例如消息发送者、公告发布人。</p>
     */
    UserInfo getUserForDisplay(Long userId);

    /** 按部门集合批量查询启用用户 */
    List<UserInfo> listUsersByDeptIds(Collection<Long> deptIds);

    /** 按关键词模糊匹配用户名或昵称 */
    List<UserInfo> searchUsersByKeyword(String keyword);

    /** 按用户名或昵称集合批量匹配 */
    List<UserInfo> listUsersByUsernamesOrNicknames(Collection<String> names);

    /** 用户拥有的角色 ID */
    List<Long> getUserRoleIds(Long userId);

    boolean hasRole(Long userId, String roleCode);

    boolean hasPermission(Long userId, String permission);

    /** 是否超级管理员 */
    default boolean isSuperAdmin(Long userId) {
        return hasRole(userId, "super_admin");
    }
}
