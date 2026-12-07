package com.admin.server.platform.support.interfaces.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 定时任务修改请求。
 */
@Data
public class SysJobUpdateReqVO {

    @NotNull(message = "任务ID不能为空")
    private Long id;

    @NotBlank(message = "任务名称不能为空")
    @Size(max = 100, message = "任务名称最多 100 个字符")
    private String jobName;

    private String jobGroup;

    @NotBlank(message = "调用目标不能为空")
    @Size(max = 500, message = "调用目标最多 500 个字符")
    private String invokeTarget;

    @NotBlank(message = "Cron 表达式不能为空")
    @Size(max = 100, message = "Cron 表达式最多 100 个字符")
    private String cronExpression;

    private Integer misfirePolicy;

    private Integer concurrent;

    private Integer status;

    @Size(max = 500, message = "备注最多 500 个字符")
    private String remark;
}
