package com.admin.server.business.workorder.application.command;

import com.admin.server.business.workorder.application.dto.AttachmentDownload;
import com.admin.server.business.workorder.application.dto.AttachmentUploadData;
import com.admin.server.business.workorder.application.port.AttachmentStoragePort;
import com.admin.server.business.workorder.application.port.DataScopePort;
import com.admin.server.business.workorder.application.visibility.TicketVisibilityRules;
import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketAttachment;
import com.admin.server.business.workorder.domain.model.TicketComment;
import com.admin.server.business.workorder.domain.model.TicketId;
import com.admin.server.business.workorder.domain.repository.TicketAttachmentRepository;
import com.admin.server.business.workorder.domain.repository.TicketCommentRepository;
import com.admin.server.business.workorder.domain.repository.TicketRepository;
import com.admin.server.shared.domain.exception.DomainException;
import com.admin.server.shared.domain.model.Actor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 工单评论与附件用例。
 */
@Slf4j
@Service
public class TicketCommentAppService {

    private final TicketRepository ticketRepository;
    private final TicketCommentRepository ticketCommentRepository;
    private final TicketAttachmentRepository ticketAttachmentRepository;
    private final AttachmentStoragePort attachmentStoragePort;
    private final TicketVisibilityRules visibilityRules;
    private final DataScopePort dataScopePort;
    private final TransactionTemplate transactionTemplate;

    public TicketCommentAppService(TicketRepository ticketRepository,
                                   TicketCommentRepository ticketCommentRepository,
                                   TicketAttachmentRepository ticketAttachmentRepository,
                                   AttachmentStoragePort attachmentStoragePort,
                                   TicketVisibilityRules visibilityRules,
                                   DataScopePort dataScopePort,
                                   TransactionTemplate transactionTemplate) {
        this.ticketRepository = ticketRepository;
        this.ticketCommentRepository = ticketCommentRepository;
        this.ticketAttachmentRepository = ticketAttachmentRepository;
        this.attachmentStoragePort = attachmentStoragePort;
        this.visibilityRules = visibilityRules;
        this.dataScopePort = dataScopePort;
        this.transactionTemplate = transactionTemplate;
    }

    @Transactional(rollbackFor = Exception.class)
    public Long createComment(Long ticketId, String content, Actor actor) {
        Ticket ticket = load(ticketId);
        assertVisible(ticket, actor);
        TicketComment comment = TicketComment.create(ticketId, actor.userId(), content);
        ticketCommentRepository.save(comment);
        return comment.getId();
    }

    /**
     * 上传附件。
     *
     * <p>物理文件写入在事务外执行，数据库落库由独立短事务保护：既避免长事务占用连接，
     * 也在落库或提交失败时删除已上传文件，防止回滚后残留孤儿文件。</p>
     */
    public Long uploadAttachment(Long ticketId, AttachmentUploadData data, Actor actor) {
        Ticket ticket = load(ticketId);
        assertVisible(ticket, actor);
        if (data.content() == null || data.size() <= 0) {
            throw new DomainException(400, "附件不能为空");
        }
        String cleanName = sanitizeFileName(data.originalName());
        String storageKey = attachmentStoragePort.store(
                cleanName, data.content(), data.size(), data.contentType());
        try {
            return transactionTemplate.execute(status -> {
                TicketAttachment attachment = TicketAttachment.create(
                        ticketId, actor.userId(), cleanName, storageKey, data.size());
                ticketAttachmentRepository.save(attachment);
                if (attachment.getId() == null) {
                    // 在事务内抛出，触发回滚后再走文件补偿，避免提交后误删有效文件
                    throw new DomainException(500, "附件保存失败");
                }
                return attachment.getId();
            });
        } catch (RuntimeException e) {
            safeDelete(storageKey);
            throw e;
        }
    }

    public AttachmentDownload downloadAttachment(Long attachmentId, Actor actor) {
        if (attachmentId == null) {
            throw new DomainException(400, "附件ID不能为空");
        }
        TicketAttachment attachment = ticketAttachmentRepository.findById(attachmentId)
                .orElseThrow(() -> new DomainException(404, "附件不存在"));
        // 附件无归属字段，需反查所属工单再判定可见性，防止按附件 id 越权下载
        Ticket ticket = load(attachment.getTicketId());
        assertVisible(ticket, actor);

        var content = attachmentStoragePort.load(attachment.getStorageKey());
        if (content == null) {
            throw new DomainException(404, "附件文件不存在");
        }
        return new AttachmentDownload(attachment.getFileName(), content);
    }

    private Ticket load(Long id) {
        return ticketRepository.findById(TicketId.of(id))
                .orElseThrow(() -> new DomainException(404, "工单不存在"));
    }

    private void assertVisible(Ticket ticket, Actor actor) {
        DataScopePort.Scope scope = dataScopePort.currentScope(actor);
        if (!visibilityRules.canSee(ticket, actor, scope)) {
            throw new DomainException(403, "无权访问该工单");
        }
    }

    /**
     * 只保留文件名本身，同时剥离 Windows 反斜杠与 Unix 正斜杠前缀，防止目录穿越。
     */
    private String sanitizeFileName(String originalName) {
        if (originalName == null || originalName.isBlank()) {
            return "file";
        }
        String normalized = originalName.replace('\\', '/');
        int lastSlash = normalized.lastIndexOf('/');
        String name = (lastSlash >= 0 ? normalized.substring(lastSlash + 1) : normalized).trim();
        if (name.isEmpty() || ".".equals(name) || "..".equals(name)) {
            return "file";
        }
        return name;
    }

    /**
     * 事务失败后的文件补偿删除：清理失败只记录告警，不能掩盖原始异常。
     */
    private void safeDelete(String storageKey) {
        try {
            attachmentStoragePort.delete(storageKey);
        } catch (Exception e) {
            log.warn("附件上传回滚后清理文件失败 storageKey={}: {}", storageKey, e.getMessage());
        }
    }
}
