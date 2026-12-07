package com.admin.server.platform.messaging.infrastructure.persistence.mapper;

import com.admin.server.platform.messaging.infrastructure.persistence.po.SmsLogDO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface SmsLogMapper extends BaseMapper<SmsLogDO> {
}
