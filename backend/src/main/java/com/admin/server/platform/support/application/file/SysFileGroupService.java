package com.admin.server.platform.support.application.file;

import com.admin.server.platform.support.infrastructure.persistence.po.SysFileGroupDO;
import com.admin.server.platform.support.interfaces.vo.SysFileGroupCreateReqVO;
import com.admin.server.platform.support.interfaces.vo.SysFileGroupUpdateReqVO;
import com.baomidou.mybatisplus.spring.service.IService;

import java.util.Map;

public interface SysFileGroupService extends IService<SysFileGroupDO> {

    Map<String, Object> listWithUngroupedCount(String fileCategory);

    void create(SysFileGroupCreateReqVO reqVO);

    void update(SysFileGroupUpdateReqVO reqVO);

    void delete(Long id);
}
