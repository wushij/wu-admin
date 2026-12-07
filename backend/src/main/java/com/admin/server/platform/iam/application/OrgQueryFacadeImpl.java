package com.admin.server.platform.iam.application;

import com.admin.server.platform.iam.api.OrgQueryFacade;
import com.admin.server.platform.iam.application.dept.DeptService;
import com.admin.server.platform.iam.application.dict.DictDataService;
import com.admin.server.platform.iam.application.role.RoleService;
import com.admin.server.platform.iam.infrastructure.cache.DictCacheService;
import com.admin.server.platform.iam.infrastructure.persistence.po.DeptDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.DictDataDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.RoleDO;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 组织、角色、字典查询契约实现：只把纯数据 DTO 暴露给兄弟上下文。
 */
@Service
public class OrgQueryFacadeImpl implements OrgQueryFacade {

    private final DeptService deptService;
    private final RoleService roleService;
    private final DictDataService dictDataService;
    private final DictCacheService dictCacheService;

    public OrgQueryFacadeImpl(DeptService deptService,
                              RoleService roleService,
                              DictDataService dictDataService,
                              DictCacheService dictCacheService) {
        this.deptService = deptService;
        this.roleService = roleService;
        this.dictDataService = dictDataService;
        this.dictCacheService = dictCacheService;
    }

    @Override
    public DeptInfo getDept(Long deptId) {
        if (deptId == null || deptId <= 0) {
            return null;
        }
        return toDept(deptService.getById(deptId));
    }

    @Override
    public List<DeptInfo> listDepts(Collection<Long> deptIds) {
        if (deptIds == null || deptIds.isEmpty()) {
            return List.of();
        }
        return deptService.listAll().stream()
                .filter(dept -> deptIds.contains(dept.getId()))
                .map(this::toDept)
                .toList();
    }

    @Override
    public List<RoleInfo> listRoles(Collection<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return List.of();
        }
        return roleService.getRoleList(roleIds).stream()
                .map(this::toRole)
                .toList();
    }

    @Override
    public List<DictItem> listDictItems(String dictType) {
        if (!StringUtils.hasText(dictType)) {
            return List.of();
        }
        List<DictDataDO> items = dictDataService.listByDictType(dictType);
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        return items.stream()
                .filter(item -> item != null && StringUtils.hasText(item.getDictValue()))
                .map(item -> new DictItem(item.getDictValue().trim(),
                        StringUtils.hasText(item.getDictLabel()) ? item.getDictLabel() : item.getDictValue()))
                .toList();
    }

    @Override
    public Map<String, String> dictLabelMap(String dictType) {
        List<DictItem> items = listDictItems(dictType);
        if (items.isEmpty()) {
            return Map.of();
        }
        Map<String, String> map = new HashMap<>();
        for (DictItem item : items) {
            map.put(item.value(), item.label());
        }
        return map;
    }

    @Override
    public void refreshDictCache() {
        dictCacheService.refreshAll();
    }

    private DeptInfo toDept(DeptDO dept) {
        if (dept == null) {
            return null;
        }
        return new DeptInfo(dept.getId(), dept.getName(), dept.getParentId(), dept.getLeaderName());
    }

    private RoleInfo toRole(RoleDO role) {
        if (role == null) {
            return null;
        }
        return new RoleInfo(role.getId(), role.getName(), role.getCode());
    }
}
