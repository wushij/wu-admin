package com.admin.server.business.workorder.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工单附件响应视图。
 *
 * <p>{@code filePath} 保留以兼容前端类型声明：新数据为 storageKey，
 * 历史数据为绝对路径；前端下载实际走 {@code /attachment/download/{id}}，不依赖该字段。</p>
 */
@Data
public class TicketAttachmentVO {

    private Long id;
    private Long ticketId;
    private Long uploaderUserId;
    private String uploaderName;
    private String fileName;
    private String filePath;
    private Long fileSize;
    private LocalDateTime createTime;
}
