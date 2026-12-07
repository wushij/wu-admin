package com.admin.server.business.workorder.domain.repository;

import com.admin.server.business.workorder.domain.model.TicketAttachment;

import java.util.List;
import java.util.Optional;

/**
 * 工单附件仓储接口。
 */
public interface TicketAttachmentRepository {

    Optional<TicketAttachment> findById(Long id);

    List<TicketAttachment> listByTicketId(Long ticketId);

    /**
     * 查询工单的全部附件（含已逻辑删除记录）。
     *
     * <p>彻底删除/定时清理时附件记录已被逻辑删除，必须用本方法拿到 storageKey 清理物理文件。</p>
     */
    List<TicketAttachment> listAllByTicketId(Long ticketId);

    TicketAttachment save(TicketAttachment attachment);

    void removeByTicketId(Long ticketId);

    void restoreByTicketId(Long ticketId);

    void purgeByTicketId(Long ticketId);
}
