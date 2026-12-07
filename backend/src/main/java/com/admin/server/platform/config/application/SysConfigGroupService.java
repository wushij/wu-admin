package com.admin.server.platform.config.application;

import com.admin.server.platform.config.infrastructure.persistence.po.SysConfigGroupDO;

import java.util.List;

public interface SysConfigGroupService {

    List<SysConfigGroupDO> listAll();

    SysConfigGroupDO getByGroupCode(String groupCode);

    void updateConfig(String groupCode, String configValue);
}
