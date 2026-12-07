package com.admin.server.platform.config.interfaces.vo;

import com.admin.server.common.core.BaseVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * SysConfigGroupVO 接口响应视图。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SysConfigGroupVO extends BaseVO {

    private String groupCode;
    private String groupName;
    private String configValue;
    private String remark;
}
