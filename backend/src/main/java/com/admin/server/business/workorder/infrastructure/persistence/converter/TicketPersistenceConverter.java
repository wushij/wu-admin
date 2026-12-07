package com.admin.server.business.workorder.infrastructure.persistence.converter;

import com.admin.server.business.workorder.domain.model.Assignee;
import com.admin.server.business.workorder.domain.model.Ticket;
import com.admin.server.business.workorder.domain.model.TicketAttachment;
import com.admin.server.business.workorder.domain.model.TicketComment;
import com.admin.server.business.workorder.domain.model.TicketId;
import com.admin.server.business.workorder.domain.model.TicketNo;
import com.admin.server.business.workorder.domain.model.TicketPriority;
import com.admin.server.business.workorder.domain.model.TicketStatus;
import com.admin.server.business.workorder.infrastructure.persistence.po.TicketAttachmentPO;
import com.admin.server.business.workorder.infrastructure.persistence.po.TicketCommentPO;
import com.admin.server.business.workorder.infrastructure.persistence.po.TicketPO;
import org.springframework.stereotype.Component;

/**
 * PO ↔ Domain 双向转换。
 *
 * <p>只做字段搬运与类型还原，不写业务规则。</p>
 */
@Component
public class TicketPersistenceConverter {

    public TicketPO toPO(Ticket ticket) {
        TicketPO po = new TicketPO();
        po.setId(ticket.getId() == null ? null : ticket.getId().value());
        po.setTicketNo(ticket.getTicketNo().value());
        po.setTitle(ticket.getTitle());
        po.setDescription(ticket.getDescription());
        po.setPriority(ticket.getPriority().name());
        po.setStatus(ticket.getStatus().name());
        po.setCreatorUserId(ticket.getCreatorUserId());
        po.setAssigneeUserId(ticket.getAssignee().userId());
        po.setDeadline(ticket.getDeadline());
        po.setClosedTime(ticket.getClosedTime());
        po.setCreateTime(ticket.getCreateTime());
        po.setUpdateTime(ticket.getUpdateTime());
        po.setVersion((int) ticket.getVersion());
        return po;
    }

    public Ticket toDomain(TicketPO po) {
        return Ticket.restore(
                TicketId.of(po.getId()),
                TicketNo.of(po.getTicketNo()),
                po.getTitle(),
                po.getDescription(),
                TicketPriority.parseOrDefault(po.getPriority()),
                TicketStatus.parse(po.getStatus()),
                po.getCreatorUserId(),
                Assignee.of(po.getAssigneeUserId()),
                po.getDeadline(),
                po.getClosedTime(),
                po.getCreateTime(),
                po.getUpdateTime(),
                po.getVersion() == null ? 0L : po.getVersion());
    }

    public TicketCommentPO toCommentPO(TicketComment comment) {
        TicketCommentPO po = new TicketCommentPO();
        po.setId(comment.getId());
        po.setTicketId(comment.getTicketId());
        po.setUserId(comment.getUserId());
        po.setContent(comment.getContent());
        po.setCreateTime(comment.getCreateTime());
        return po;
    }

    public TicketComment toCommentDomain(TicketCommentPO po) {
        return TicketComment.restore(po.getId(), po.getTicketId(), po.getUserId(),
                po.getContent(), po.getCreateTime());
    }

    public TicketAttachmentPO toAttachmentPO(TicketAttachment attachment) {
        TicketAttachmentPO po = new TicketAttachmentPO();
        po.setId(attachment.getId());
        po.setTicketId(attachment.getTicketId());
        po.setUploaderUserId(attachment.getUploaderUserId());
        po.setFileName(attachment.getFileName());
        po.setFilePath(attachment.getStorageKey());
        po.setFileSize(attachment.getFileSize());
        po.setCreateTime(attachment.getCreateTime());
        return po;
    }

    public TicketAttachment toAttachmentDomain(TicketAttachmentPO po) {
        return TicketAttachment.restore(po.getId(), po.getTicketId(), po.getUploaderUserId(),
                po.getFileName(), po.getFilePath(), po.getFileSize(), po.getCreateTime());
    }
}
