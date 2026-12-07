package com.admin.server.platform.support.interfaces.vo;

import com.admin.server.common.core.BaseVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * SysJobLogVO 接口响应视图。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysJobLogVO extends BaseVO {

    private String jobName;
    private String jobGroup;
    private String invokeTarget;
    private String jobMessage;
    private Integer status;
    private String exceptionInfo;
    private LocalDateTime startTime;
    private LocalDateTime stopTime;
    private Long durationMs;
}
