package com.admin.server.platform.iam.application.user;

import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.platform.iam.application.user.dto.UserView;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 用户读服务：只承担查询与展示数据组装，不修改任何数据。
 *
 * <p>对外返回 {@link UserView} 读模型，不泄露 {@code UserDO}。</p>
 */
public interface UserQueryService {

    List<UserView> listAll();

    /** 获得所有状态启用的用户列表 */
    List<UserView> getEnabledUserList();

    /** 根据用户ID集合批量获取用户列表 */
    List<UserView> getUserList(Collection<Long> ids);

    /** 根据部门ID集合获取用户列表 */
    List<UserView> getUserListByDeptIds(Collection<Long> deptIds);

    PageResult<UserView> page(PageParam pageParam, String keyword, String username, String mobile,
                              Integer status, Long deptId, Long postId, Boolean loginLocked);

    UserView getDetail(Long id);

    /**
     * 读取用户展示信息（昵称、头像、用户名），不受当前用户组织数据权限约束。
     *
     * <p>仅用于「把他人名字/头像展示给当前用户」的场景，例如消息发送者、公告发布人。
     * 管理端按 ID 查看用户资料仍须使用 {@link #getDetail(Long)}——它带数据范围校验，
     * 普通用户越权查询会得到 403。</p>
     */
    UserView getUserForDisplay(Long id);

    PageResult<UserView> recyclePage(PageParam pageParam, String username,
                                     String mobile, Integer status, Long deptId);

    Set<Long> getRoleIds(Long userId);

    /** 根据关键词模糊匹配用户（用户名或昵称），返回未删除的用户列表 */
    List<UserView> searchUsersByKeyword(String keyword);

    /** 根据用户名或昵称集合批量匹配用户 */
    List<UserView> listUsersByUsernamesOrNicknames(Collection<String> names);
}
