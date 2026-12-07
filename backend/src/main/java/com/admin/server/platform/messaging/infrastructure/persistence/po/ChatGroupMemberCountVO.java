package com.admin.server.platform.messaging.infrastructure.persistence.po;

import lombok.Data;

@Data
public class ChatGroupMemberCountVO {
    private Long groupId;
    private Long memberCount;
}
