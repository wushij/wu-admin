package com.admin.server.platform.config.interfaces.vo;

import com.admin.server.common.core.BaseVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * LoginLogVO 接口响应视图。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class LoginLogVO extends BaseVO {

    private Long userId;
    private String username;
    private String ipaddr;
    private String loginLocation;
    private String browser;
    private String os;
    private Integer status;
    private String msg;
    private LocalDateTime loginTime;
}
