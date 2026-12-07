package com.admin.server.platform.iam.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_dict_type")
public class DictTypeDO extends BaseDO {

    private String dictName;
    private String dictType;
    private Integer status;
    private String remark;

    @TableField(exist = false)
    private Long dataCount;
}
