package com.admin.server.platform.iam.application.role;

import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.platform.iam.interfaces.vo.RoleCreateReqVO;
import com.admin.server.platform.iam.interfaces.vo.RoleUpdateReqVO;
import com.admin.server.platform.iam.infrastructure.persistence.po.RoleDO;

import java.util.List;
import java.util.Set;

public interface RoleService {

    List<RoleDO> list(String name, Integer status);

    PageResult<RoleDO> page(PageParam pageParam);

    RoleDO getById(Long id);

    Long create(RoleCreateReqVO reqVO);

    void update(RoleUpdateReqVO reqVO);

    void delete(Long id);

    PageResult<RoleDO> recyclePage(PageParam pageParam, String name, Integer status);

    void restore(Long id);

    void deletePermanent(Long id);

    Set<Long> getMenuIdsForAssign(Long roleId);

    void assignMenu(Long roleId, Set<Long> menuIds);

    void updateStatus(Long id, Integer status);

    /** 按主键批量查询角色（导出等场景使用） */
    java.util.List<RoleDO> getRoleList(java.util.Collection<Long> ids);
}
