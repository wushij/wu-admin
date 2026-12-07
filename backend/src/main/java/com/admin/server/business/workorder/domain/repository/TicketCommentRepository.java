package com.admin.server.business.workorder.domain.repository;

import com.admin.server.business.workorder.domain.model.TicketComment;

import java.util.List;

/**
 * 工单评论仓储接口。
 */
public interface TicketCommentRepository {

    List<TicketComment> listByTicketId(Long ticketId);

    TicketComment save(TicketComment comment);

    /** 按工单逻辑删除评论 */
    void removeByTicketId(Long ticketId);

    /** 按工单恢复评论 */
    void restoreByTicketId(Long ticketId);

    /** 按工单彻底删除评论 */
    void purgeByTicketId(Long ticketId);
}
