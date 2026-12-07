package com.admin.server.platform.messaging.interfaces.vo;

import com.admin.server.common.core.BaseVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * SmsLogVO 接口响应视图。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SmsLogVO extends BaseVO {

    private String phone;
    private String content;
    private String smsType;
    private String templateId;
    private String templateParams;
    private String provider;
    private Integer status;
    private String resultMsg;
    private String bizId;
    private LocalDateTime sendTime;
    private Long userId;
    private String bizType;
    private String ip;
}
