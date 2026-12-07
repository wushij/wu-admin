package com.admin.server.platform.iam.application.dict;

import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.platform.iam.infrastructure.persistence.po.DictTypeDO;
import com.admin.server.platform.iam.interfaces.vo.DictTypeCreateReqVO;
import com.admin.server.platform.iam.interfaces.vo.DictTypeUpdateReqVO;

import java.util.List;

public interface DictTypeService {

    PageResult<DictTypeDO> page(Integer pageNo, Integer pageSize, String dictName, String dictType, Integer status);

    List<DictTypeDO> listEnabled();

    DictTypeDO getById(Long id);

    void create(DictTypeCreateReqVO reqVO);

    void update(DictTypeUpdateReqVO reqVO);

    void delete(Long id);

    /** 复制类型及其全部数据项 */
    void copy(Long id);

    PageResult<DictTypeDO> recyclePage(PageParam pageParam, String dictName, String dictType);

    void restore(Long id);

    void deletePermanent(Long id);
}
