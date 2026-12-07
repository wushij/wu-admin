package com.admin.server.platform.config.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_config_group")
public class SysConfigGroupDO extends BaseDO {

    private String groupCode;
    private String groupName;
    private String configValue;
    private String remark;
}
