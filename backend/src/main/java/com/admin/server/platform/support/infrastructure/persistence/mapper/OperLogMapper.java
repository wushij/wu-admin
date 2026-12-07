package com.admin.server.platform.support.infrastructure.persistence.mapper;

import com.admin.server.platform.support.infrastructure.persistence.po.OperLogDO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OperLogMapper extends BaseMapper<OperLogDO> {
}
