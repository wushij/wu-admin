package com.admin.server.platform.messaging.interfaces.vo;

import com.admin.server.common.core.BaseVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * ChatGroupMessageVO 接口响应视图。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ChatGroupMessageVO extends BaseVO {

    private Long groupId;
    private Long senderId;
    private String senderName;
    private String senderAvatar;
    private String content;
    private Integer msgType;
    private String mentionIds;
    private LocalDateTime sendTime;
}
