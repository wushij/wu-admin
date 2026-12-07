package com.admin.server.business.workorder.application.dto.view;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 工单附件读模型。
 */
@Data
public class TicketAttachmentView {

    private Long id;
    private Long ticketId;
    private Long uploaderUserId;
    private String uploaderName;
    private String fileName;
    private String filePath;
    private Long fileSize;
    private LocalDateTime createTime;
}
