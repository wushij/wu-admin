package com.admin.server.platform.config.infrastructure.persistence.mapper;

import com.admin.server.platform.config.infrastructure.persistence.po.LoginLogDO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * 登录日志 Mapper
 */
@Mapper
public interface LoginLogMapper extends BaseMapper<LoginLogDO> {
}
