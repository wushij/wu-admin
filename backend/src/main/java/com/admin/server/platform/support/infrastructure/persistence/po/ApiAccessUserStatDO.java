package com.admin.server.platform.support.infrastructure.persistence.po;

import lombok.Data;

/**
 * API 用户访问排行统计聚合数据对象
 */
@Data
public class ApiAccessUserStatDO {
    private Long userId;
    private Long count;
}
