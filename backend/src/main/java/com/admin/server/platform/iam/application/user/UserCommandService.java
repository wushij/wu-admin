package com.admin.server.platform.iam.application.user;

import com.admin.server.platform.iam.interfaces.vo.AssignRoleReqVO;
import com.admin.server.platform.iam.interfaces.vo.UserCreateReqVO;
import com.admin.server.platform.iam.interfaces.vo.UserUpdateReqVO;

/**
 * 用户写服务：承担用户创建、修改、删除、恢复及账号状态类操作。
 */
public interface UserCommandService {

    Long createUser(UserCreateReqVO reqVO);

    void updateUser(UserUpdateReqVO reqVO);

    void deleteUser(Long id);

    void restore(Long id);

    void deletePermanent(Long id);

    void assignRole(AssignRoleReqVO reqVO);

    void updateStatus(Long id, Integer status);

    void resetPassword(Long id, String rawPassword);

    void kickOut(Long userId);

    /** 解除登录失败临时锁定（Redis） */
    void unlockLogin(Long id);

    /** 处理用户注册审核结果（通过或驳回） */
    void handleRegisterAudit(Long userId, boolean approved);
}
