package com.admin.server.shared.domain.model;

/**
 * 当前操作者。
 *
 * <p>由 {@code interfaces} 层从登录态装配后传入应用层，领域层只依赖这个纯数据对象，
 * 不直接调用 {@code StpUtil} 等框架 API。</p>
 *
 * @param userId      用户主键
 * @param username    登录名
 * @param displayName 展示名（昵称优先）
 * @param superAdmin  是否超级管理员
 */
public record Actor(Long userId, String username, String displayName, boolean superAdmin) {

    /**
     * 判断是否为指定用户。
     */
    public boolean is(Long otherUserId) {
        return otherUserId != null && otherUserId.equals(userId);
    }
}
