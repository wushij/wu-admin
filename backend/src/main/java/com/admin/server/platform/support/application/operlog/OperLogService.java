package com.admin.server.platform.support.application.operlog;

import com.admin.server.common.core.PageResult;
import com.admin.server.platform.support.infrastructure.persistence.po.OperLogDO;

public interface OperLogService {

    PageResult<OperLogDO> page(Integer pageNo, Integer pageSize, String title, String operName, Integer status);

    void recordLog(OperLogDO operLog);

    void delete(Long id);

    void clean();

    /** 清理早于指定时间的日志，返回删除条数 */
    int purgeBefore(java.time.LocalDateTime cutoff);
}
