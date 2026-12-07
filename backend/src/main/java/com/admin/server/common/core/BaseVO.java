package com.admin.server.common.core;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 接口响应视图基类。
 *
 * <p>承载所有实体都有的通用字段，让各 VO 只声明业务字段，避免重复。</p>
 */
@Data
public class BaseVO {

    private Long id;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private String creator;

    private String updater;

    private Integer deleted;
}
