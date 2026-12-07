package com.admin.server.platform.messaging.interfaces.vo;

import com.admin.server.common.core.BaseVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** EmailLogVO 接口响应视图。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class EmailLogVO extends BaseVO {

    private String email;
    private String subject;
    private String content;
    private String scene;
    private String provider;
    private Integer status;
    private String resultMsg;
    private String ip;
}
