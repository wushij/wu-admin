package com.admin.server.platform.assistant.infrastructure.persistence.mapper;

import com.admin.server.platform.assistant.infrastructure.persistence.po.AiModelDO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface AiModelMapper extends BaseMapper<AiModelDO> {
}
