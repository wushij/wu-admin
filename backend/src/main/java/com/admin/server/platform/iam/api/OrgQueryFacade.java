package com.admin.server.platform.iam.api;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 组织、角色、字典查询契约（供兄弟上下文调用）。
 *
 * <p>调用方只依赖纯数据 DTO，不接触 iam 的 {@code DeptDO}/{@code RoleDO}/
 * {@code DictDataDO} 与 Mapper。</p>
 */
public interface OrgQueryFacade {

    record DeptInfo(Long id, String name, Long parentId, String leaderName) {
    }

    record RoleInfo(Long id, String name, String code) {
    }

    record DictItem(String value, String label) {
    }

    DeptInfo getDept(Long deptId);

    List<DeptInfo> listDepts(Collection<Long> deptIds);

    List<RoleInfo> listRoles(Collection<Long> roleIds);

    List<DictItem> listDictItems(String dictType);

    /** 字典值 → 标签映射，导出等场景直接使用 */
    Map<String, String> dictLabelMap(String dictType);

    /** 刷新字典缓存 */
    void refreshDictCache();
}
