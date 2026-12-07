package com.admin.server.business.workorder.application.dto;

/**
 * 注册审核单的申请人数据。
 *
 * <p>刻意不接收 {@code UserDO}：应用层不得依赖旧模块的持久化对象。</p>
 */
public record RegisterApplicantData(
        Long userId,
        String username,
        String nickname,
        String mobile) {
}
