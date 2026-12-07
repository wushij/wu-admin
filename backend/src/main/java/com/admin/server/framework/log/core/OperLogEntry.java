package com.admin.server.framework.log.core;

import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * 操作日志数据载体（SPI 传输对象）。
 *
 * <p>只承载一次请求的操作日志快照，不含任何框架注解与业务语义。
 * {@code framework} 侧的切面负责构造它，落库实现负责把它转成持久化对象。</p>
 */
@Getter
@Builder
public class OperLogEntry {

    /** 模块标题 */
    private final String title;

    /** 业务类型（对应 {@code BusinessType} 的枚举值） */
    private final Integer businessType;

    /** 方法全限定名 */
    private final String method;

    /** HTTP 方法 */
    private final String requestMethod;

    /** 请求 URL */
    private final String requestUrl;

    /** 请求参数（已脱敏、已截断） */
    private final String requestParams;

    /** 响应结果（已脱敏、已截断） */
    private final String responseResult;

    /** 状态：0=成功 1=失败 */
    private final Integer status;

    /** 错误信息 */
    private final String errorMsg;

    /** 耗时（毫秒） */
    private final Long costTime;

    /** 操作人展示名 */
    private final String operatorName;

    /** 操作人 IP */
    private final String operatorIp;

    /** 操作时间 */
    private final LocalDateTime operateTime;
}
