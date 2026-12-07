package com.admin.server.platform.config.application;

import com.admin.server.platform.config.infrastructure.persistence.po.LoginLogDO;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

/**
 * 登录日志 Service 接口
 */
public interface LoginLogService {

    Page<LoginLogDO> getPage(Integer pageNo, Integer pageSize, String username, String ipaddr, Integer status);

    /**
     * 同步写入登录日志（成功登录用，避免工作台统计读到旧值）
     */
    void record(LoginLogDO log);

    /**
     * 异步写入登录日志（不阻塞登录接口）
     */
    void recordAsync(LoginLogDO log);

    void delete(Long id);

    void clear();

    /** 统计指定时间之后的登录次数（status 为 null 查全部，0 成功，1 失败） */
    long countByStartTime(java.time.LocalDateTime startTime, Integer status);

    /** 清理早于指定时间的日志，返回删除条数 */
    int purgeBefore(java.time.LocalDateTime cutoff);
}
