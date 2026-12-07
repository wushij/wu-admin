package com.admin.server.platform.messaging.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_notice")
public class NoticeDO extends BaseDO {

    private Long userId;

    private String title;

    private String content;

    private String bizType;

    private Long bizId;

    /**
     * 0-未读 1-已读
     */
    private Integer readStatus;
}
