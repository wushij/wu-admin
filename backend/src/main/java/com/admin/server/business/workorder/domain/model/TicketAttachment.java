package com.admin.server.business.workorder.domain.model;

import com.admin.server.shared.domain.exception.DomainException;

import java.time.LocalDateTime;

/**
 * 工单附件（聚合内实体）。
 *
 * <p>{@code storageKey} 是新存储抽象下的对象键（{@code ticket/<uuid>_<name>}），
 * 历史数据可能是绝对路径，由存储端口负责兼容。</p>
 */
public class TicketAttachment {

    private Long id;
    private Long ticketId;
    private Long uploaderUserId;
    private String fileName;
    private String storageKey;
    private Long fileSize;
    private LocalDateTime createTime;

    private TicketAttachment() {
    }

    public static TicketAttachment create(Long ticketId, Long uploaderUserId, String fileName,
                                          String storageKey, Long fileSize) {
        if (ticketId == null || ticketId <= 0) {
            throw new DomainException(400, "工单ID不能为空");
        }
        if (uploaderUserId == null || uploaderUserId <= 0) {
            throw new DomainException(400, "上传用户不能为空");
        }
        if (fileName == null || fileName.isBlank()) {
            throw new DomainException(400, "文件名不能为空");
        }
        if (storageKey == null || storageKey.isBlank()) {
            throw new DomainException(400, "存储键不能为空");
        }
        TicketAttachment attachment = new TicketAttachment();
        attachment.ticketId = ticketId;
        attachment.uploaderUserId = uploaderUserId;
        attachment.fileName = fileName;
        attachment.storageKey = storageKey;
        attachment.fileSize = fileSize == null ? 0L : fileSize;
        return attachment;
    }

    public static TicketAttachment restore(Long id, Long ticketId, Long uploaderUserId, String fileName,
                                           String storageKey, Long fileSize, LocalDateTime createTime) {
        TicketAttachment attachment = new TicketAttachment();
        attachment.id = id;
        attachment.ticketId = ticketId;
        attachment.uploaderUserId = uploaderUserId;
        attachment.fileName = fileName;
        attachment.storageKey = storageKey;
        attachment.fileSize = fileSize;
        attachment.createTime = createTime;
        return attachment;
    }

    public void markPersisted(Long persistedId) {
        this.id = persistedId;
    }

    public Long getId() {
        return id;
    }

    public Long getTicketId() {
        return ticketId;
    }

    public Long getUploaderUserId() {
        return uploaderUserId;
    }

    public String getFileName() {
        return fileName;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public Long getFileSize() {
        return fileSize;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }
}
