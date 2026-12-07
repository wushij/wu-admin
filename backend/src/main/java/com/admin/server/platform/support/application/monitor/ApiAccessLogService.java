package com.admin.server.platform.support.application.monitor;

import com.admin.server.common.core.PageResult;
import com.admin.server.platform.support.infrastructure.persistence.po.ApiAccessLogDO;
import com.baomidou.mybatisplus.spring.service.IService;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

public interface ApiAccessLogService extends IService<ApiAccessLogDO> {

    void pushToRedis(ApiAccessLogDO log);

    void flushFromRedisToDb();

    PageResult<ApiAccessLogDO> page(Integer pageNo, Integer pageSize, Long userId, String apiPath, String method,
                                    Integer success, LocalDateTime startTime, LocalDateTime endTime);

    Map<String, Object> getStatistics(LocalDate startDate, LocalDate endDate);

    /** 清理早于指定时间的日志，返回删除条数 */
    int purgeBefore(java.time.LocalDateTime cutoff);
}
