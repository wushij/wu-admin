package com.admin.server.platform.support.infrastructure.persistence.po;

import lombok.Data;

/**
 * API 访问汇总统计聚合数据对象
 */
@Data
public class ApiAccessSummaryDO {
    private Long totalCount;
    private Long successCount;
}
