package com.admin.server.platform.iam.application.dict;

import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.platform.iam.infrastructure.persistence.po.DictDataDO;
import com.admin.server.platform.iam.interfaces.vo.DictDataCreateReqVO;
import com.admin.server.platform.iam.interfaces.vo.DictDataUpdateReqVO;

import java.util.List;
import java.util.Map;

public interface DictDataService {

    PageResult<DictDataDO> page(Integer pageNo, Integer pageSize, String dictType, String dictLabel, Integer status);

    List<DictDataDO> listByDictType(String dictType);

    List<DictDataDO> listByDictTypeForManage(String dictType);

    DictDataDO getById(Long id);

    void create(DictDataCreateReqVO reqVO);

    void update(DictDataUpdateReqVO reqVO);

    void delete(Long id);

    PageResult<DictDataDO> recyclePage(PageParam pageParam, String dictType, String dictLabel);

    void restore(Long id);

    void deletePermanent(Long id);

    long countByDictType(String dictType);

    /** 批量按类型编码拉取（供表单下拉） */
    Map<String, List<DictDataDO>> batchByTypes(List<String> dictTypes);

    /** 刷新字典全量缓存（管理端手动触发） */
    void refreshCache();
}
