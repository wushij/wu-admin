package com.admin.server.platform.messaging.infrastructure.persistence.po;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ChatPeerLatestVO {
    private Long peerId;
    private String content;
    private Integer msgType;
    private LocalDateTime sendTime;
}
