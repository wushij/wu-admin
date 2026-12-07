package com.admin.server.platform.config.api;

import com.admin.server.common.core.PageResult;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 登录日志契约（供兄弟上下文记录、查询与清理登录日志）。
 *
 * <p>调用方只依赖纯数据 DTO，不接触 {@code LoginLogDO}/{@code LoginLogMapper}。</p>
 */
public interface LoginLogFacade {

    record LoginLogEntry(Long userId, String username, String ipaddr, String loginLocation,
                         String browser, String os, Integer status, String msg, LocalDateTime loginTime) {
    }

    record LoginLogInfo(Long id, Long userId, String username, String ipaddr, String loginLocation,
                        String browser, String os, Integer status, String msg, LocalDateTime loginTime) {
    }

    void record(LoginLogEntry entry);

    void recordAsync(LoginLogEntry entry);

    PageResult<LoginLogInfo> page(int pageNo, int pageSize, String username, String ipaddr, Integer status);

    /** 个人登录记录：userId 或 username 命中即可 */
    PageResult<LoginLogInfo> pageByUser(Long userId, String username, int pageNo, int pageSize);

    /** 个人最近一次成功登录 */
    LoginLogInfo getLatestSuccessByUser(Long userId, String username);

    /** 按 IP 集合查询登录日志（用于锁定 IP 反查账号） */
    List<LoginLogInfo> listByIpAddresses(Collection<String> ipAddresses);

    /** 用户名 → 最近一次登录 IP */
    Map<String, String> latestIpByUsernames(Collection<String> usernames);

    long countByStartTime(LocalDateTime startTime, Integer status);

    int purgeBefore(LocalDateTime cutoff);
}
