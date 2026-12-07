package com.admin.server.platform.iam.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_post")
public class PostDO extends BaseDO {
    private Long parentId;
    private String postCode;
    private String postName;
    private Integer sort;
    private Integer status;
    private String remark;

    @TableField(exist = false)
    private List<PostDO> children;

    @TableField(exist = false)
    private Long userCount;
}
