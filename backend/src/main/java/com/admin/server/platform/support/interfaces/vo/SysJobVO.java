package com.admin.server.platform.support.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 定时任务视图对象。
 *
 * <p>独立字段声明，不继承持久化对象：避免把 {@code deleted}/{@code creator} 等
 * 内部字段随响应体泄露给前端。</p>
 */
@Data
public class SysJobVO {

    private Long id;

    private String jobName;

    private String jobGroup;

    private String invokeTarget;

    private String cronExpression;

    /** 1 立即执行 / 2 执行一次 / 3 放弃执行 */
    private Integer misfirePolicy;

    /** 0 允许并发 / 1 禁止 */
    private Integer concurrent;

    /** 0 暂停 / 1 正常 */
    private Integer status;

    private String remark;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    /** 下次执行时间（已暂停则为空） */
    private String nextFireTime;

    /** Cron 可读说明 */
    private String cronHint;
}
