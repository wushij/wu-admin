package com.admin.server.business.workorder.domain.model;

import com.admin.server.shared.domain.exception.DomainException;

import java.time.LocalDateTime;

/**
 * 工单评论（聚合内实体）。
 *
 * <p>评论依附于工单存在，不单独构成聚合；删除工单时一并清理。</p>
 */
public class TicketComment {

    private static final int CONTENT_MAX_LENGTH = 1000;

    private Long id;
    private Long ticketId;
    private Long userId;
    private String content;
    private LocalDateTime createTime;

    private TicketComment() {
    }

    public static TicketComment create(Long ticketId, Long userId, String content) {
        if (ticketId == null || ticketId <= 0) {
            throw new DomainException(400, "工单ID不能为空");
        }
        if (userId == null || userId <= 0) {
            throw new DomainException(400, "评论用户不能为空");
        }
        TicketComment comment = new TicketComment();
        comment.ticketId = ticketId;
        comment.userId = userId;
        comment.content = normalizeContent(content);
        return comment;
    }

    public static TicketComment restore(Long id, Long ticketId, Long userId,
                                        String content, LocalDateTime createTime) {
        TicketComment comment = new TicketComment();
        comment.id = id;
        comment.ticketId = ticketId;
        comment.userId = userId;
        comment.content = content;
        comment.createTime = createTime;
        return comment;
    }

    private static String normalizeContent(String content) {
        if (content == null || content.isBlank()) {
            throw new DomainException(400, "评论内容不能为空");
        }
        String trimmed = content.trim();
        if (trimmed.length() > CONTENT_MAX_LENGTH) {
            throw new DomainException(400, "评论内容不能超过 " + CONTENT_MAX_LENGTH + " 字");
        }
        return trimmed;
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

    public Long getUserId() {
        return userId;
    }

    public String getContent() {
        return content;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }
}
