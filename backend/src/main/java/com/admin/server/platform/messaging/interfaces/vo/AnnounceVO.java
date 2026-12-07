package com.admin.server.platform.messaging.interfaces.vo;

import com.admin.server.common.core.BaseVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * AnnounceVO 接口响应视图。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AnnounceVO extends BaseVO {

    private String title;
    private String content;
    private Integer noticeType;
    private String channels;
    private Integer targetType;
    private String targetIds;
    private Integer status;
    private Long createBy;
    private String createName;
}
