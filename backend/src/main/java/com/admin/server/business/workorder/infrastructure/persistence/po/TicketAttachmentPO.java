package com.admin.server.business.workorder.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 工单附件持久化对象。
 *
 * <p>{@code filePath} 字段兼容两种形态：新数据为 {@code ticket/<object>} 形式的 storageKey，
 * 历史数据为绝对路径。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_ticket_attachment")
public class TicketAttachmentPO extends BaseDO {

    private Long ticketId;

    private Long uploaderUserId;

    private String fileName;

    private String filePath;

    private Long fileSize;
}
