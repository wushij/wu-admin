package com.admin.server.business.workorder.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 工单评论持久化对象。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_ticket_comment")
public class TicketCommentPO extends BaseDO {

    private Long ticketId;

    private Long userId;

    private String content;
}
