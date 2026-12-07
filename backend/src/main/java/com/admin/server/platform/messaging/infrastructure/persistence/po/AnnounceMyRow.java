package com.admin.server.platform.messaging.infrastructure.persistence.po;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 「我的通知」分页查询投影。
 *
 * <p>列表需要与 {@code sys_announce} 联表，只取「已发布且未逻辑删除」的通知；
 * 单独查 {@code sys_user_announce} 会把公告删除后残留的投递记录也计入总数。
 */
@Data
public class AnnounceMyRow {
    private Long id;
    private String title;
    private String content;
    private Integer noticeType;
    private Integer status;
    private Long createBy;
    private String createName;
    private LocalDateTime createTime;
    private Integer isRead;
    private LocalDateTime readTime;
}
