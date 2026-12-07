package com.admin.server.platform.iam.api;

import com.admin.server.common.core.PageResult;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 用户分页导出契约。
 *
 * <p>导出需要读取用户多字段快照（含手机号、邮箱、部门、角色），
 * 通过本契约返回纯数据 DTO，避免 support 模块直接依赖 {@code UserDO}
 * 与带数据权限的 {@code UserQueryService.page}。</p>
 */
public interface UserExportFacade {

    record UserPageQuery(int pageNo, int pageSize, String keyword, String username, String mobile,
                         Integer status, Long deptId, Long postId) {
    }

    record UserExportInfo(Long id, String username, String nickname, String mobile, String email,
                          Integer status, String deptName, Set<Long> roleIds,
                          String postNames, LocalDateTime createTime) {
    }

    PageResult<UserExportInfo> pageUsers(UserPageQuery query);
}
