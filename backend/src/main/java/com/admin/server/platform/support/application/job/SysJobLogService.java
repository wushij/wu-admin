package com.admin.server.platform.support.application.job;

import com.admin.server.common.core.PageResult;
import com.admin.server.platform.support.infrastructure.persistence.po.SysJobLogDO;

import java.util.Map;

public interface SysJobLogService {
    void recordLog(SysJobLogDO log);

    PageResult<SysJobLogDO> page(Integer pageNo, Integer pageSize, String jobName, String jobGroup, Integer status);

    Map<String, Object> statistics();

    /** 物理清空全部调度日志 */
    void cleanAll();

    /** 物理清空指定任务范围的调度日志 */
    void cleanScope(String jobName, String jobGroup);

    /** 物理清理早于指定天数的调度日志（定时任务保留策略） */
    int cleanOlderThan(int days);
}
