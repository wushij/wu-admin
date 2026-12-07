package com.admin.server.platform.support.interfaces.vo;

import com.admin.server.common.core.BaseVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * ApiAccessLogVO 接口响应视图。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ApiAccessLogVO extends BaseVO {

    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private String apiPath;
    private String method;
    private Integer statusCode;
    private Integer success;
    private Long costTime;
    private String ip;
    private Long userId;
    private String username;
}
