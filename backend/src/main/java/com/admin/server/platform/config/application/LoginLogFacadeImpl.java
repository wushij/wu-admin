package com.admin.server.platform.config.application;

import com.admin.server.common.core.PageResult;
import com.admin.server.platform.config.api.LoginLogFacade;
import com.admin.server.platform.config.infrastructure.persistence.mapper.LoginLogMapper;
import com.admin.server.platform.config.infrastructure.persistence.po.LoginLogDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 登录日志契约实现。
 */
@Service
public class LoginLogFacadeImpl implements LoginLogFacade {

    private final LoginLogService loginLogService;
    private final LoginLogMapper loginLogMapper;

    public LoginLogFacadeImpl(LoginLogService loginLogService, LoginLogMapper loginLogMapper) {
        this.loginLogService = loginLogService;
        this.loginLogMapper = loginLogMapper;
    }

    @Override
    public void record(LoginLogEntry entry) {
        loginLogService.record(toDO(entry));
    }

    @Override
    public void recordAsync(LoginLogEntry entry) {
        loginLogService.recordAsync(toDO(entry));
    }

    @Override
    public PageResult<LoginLogInfo> page(int pageNo, int pageSize, String username, String ipaddr, Integer status) {
        Page<LoginLogDO> page = loginLogService.getPage(pageNo, pageSize, username, ipaddr, status);
        return PageResult.of(page.getRecords().stream().map(this::toInfo).toList(), page.getTotal());
    }

    @Override
    public PageResult<LoginLogInfo> pageByUser(Long userId, String username, int pageNo, int pageSize) {
        Page<LoginLogDO> page = loginLogMapper.selectPage(
                new Page<>(pageNo, pageSize),
                userScope(userId, username).orderByDesc(LoginLogDO::getLoginTime));
        return PageResult.of(page.getRecords().stream().map(this::toInfo).toList(), page.getTotal());
    }

    @Override
    public LoginLogInfo getLatestSuccessByUser(Long userId, String username) {
        LoginLogDO log = loginLogMapper.selectOne(userScope(userId, username)
                .eq(LoginLogDO::getStatus, 0)
                .orderByDesc(LoginLogDO::getLoginTime)
                .last("LIMIT 1"));
        return log == null ? null : toInfo(log);
    }

    @Override
    public List<LoginLogInfo> listByIpAddresses(Collection<String> ipAddresses) {
        if (ipAddresses == null || ipAddresses.isEmpty()) {
            return List.of();
        }
        List<LoginLogDO> logs = loginLogMapper.selectList(new LambdaQueryWrapper<LoginLogDO>()
                .in(LoginLogDO::getIpaddr, ipAddresses)
                .isNotNull(LoginLogDO::getUsername)
                .ne(LoginLogDO::getUsername, "")
                .orderByDesc(LoginLogDO::getLoginTime));
        return logs.stream().map(this::toInfo).toList();
    }

    @Override
    public Map<String, String> latestIpByUsernames(Collection<String> usernames) {
        if (usernames == null || usernames.isEmpty()) {
            return Map.of();
        }
        List<LoginLogDO> logs = loginLogMapper.selectList(new LambdaQueryWrapper<LoginLogDO>()
                .in(LoginLogDO::getUsername, usernames)
                .isNotNull(LoginLogDO::getIpaddr)
                .ne(LoginLogDO::getIpaddr, "")
                .orderByDesc(LoginLogDO::getLoginTime));
        Map<String, String> map = new HashMap<>();
        for (LoginLogDO log : logs) {
            if (log.getUsername() != null && log.getIpaddr() != null) {
                map.putIfAbsent(log.getUsername().trim(), log.getIpaddr().trim());
            }
        }
        return map;
    }

    @Override
    public long countByStartTime(LocalDateTime startTime, Integer status) {
        return loginLogService.countByStartTime(startTime, status);
    }

    @Override
    public int purgeBefore(LocalDateTime cutoff) {
        return loginLogService.purgeBefore(cutoff);
    }

    private LambdaQueryWrapper<LoginLogDO> userScope(Long userId, String username) {
        return new LambdaQueryWrapper<LoginLogDO>()
                .and(w -> w.eq(LoginLogDO::getUserId, userId)
                        .or()
                        .eq(LoginLogDO::getUsername, username));
    }

    private LoginLogDO toDO(LoginLogEntry entry) {
        if (entry == null) {
            return null;
        }
        LoginLogDO log = new LoginLogDO();
        log.setUserId(entry.userId());
        log.setUsername(entry.username());
        log.setIpaddr(entry.ipaddr());
        log.setLoginLocation(entry.loginLocation());
        log.setBrowser(entry.browser());
        log.setOs(entry.os());
        log.setStatus(entry.status());
        log.setMsg(entry.msg());
        log.setLoginTime(entry.loginTime());
        return log;
    }

    private LoginLogInfo toInfo(LoginLogDO log) {
        return new LoginLogInfo(
                log.getId(),
                log.getUserId(),
                log.getUsername(),
                log.getIpaddr(),
                log.getLoginLocation(),
                log.getBrowser(),
                log.getOs(),
                log.getStatus(),
                log.getMsg(),
                log.getLoginTime());
    }
}
