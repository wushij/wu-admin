package com.admin.server.platform.messaging.interfaces.vo;

import com.admin.server.common.core.BaseVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * AnnounceSendLogVO 接口响应视图。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AnnounceSendLogVO extends BaseVO {

    private Long announceId;
    private String channel;
    private Integer status;
    private Integer targetCount;
    private Integer successCount;
    private String errorMsg;
    private LocalDateTime sendTime;
}
