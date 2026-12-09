package com.admin.server.platform.security.api;

import com.admin.server.common.core.BaseVO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * SecurityEventVO 接口响应视图。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SecurityEventVO extends BaseVO {

    private String eventType;
    private String principal;
    /**
     * 登录账号（主体为 user 时由用户中心批量回填，便于运营直接识别账号）
     */
    private String username;
    /**
     * 用户昵称（主体为 user 时由用户中心批量回填）
     */
    private String nickname;
    private String ipaddr;
    private String requestUri;
    private String requestMethod;
    private String userAgent;
    private Integer riskDelta;
    private Integer totalRiskScore;
    private String action;
    private String reason;
}
