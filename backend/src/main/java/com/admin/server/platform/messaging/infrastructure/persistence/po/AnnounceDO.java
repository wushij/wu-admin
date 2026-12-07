package com.admin.server.platform.messaging.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_announce")
public class AnnounceDO extends BaseDO {
    private String title;
    private String content;
    private Integer noticeType;
    private String channels;
    private Integer targetType;
    private String targetIds;
    private Integer status;
    private Long createBy;
    private String createName;
}
