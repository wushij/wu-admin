package com.admin.server.platform.messaging.infrastructure.persistence.po;

import lombok.Data;

@Data
public class ChatPeerUnreadVO {
    private Long senderId;
    private Long unreadCount;
}
