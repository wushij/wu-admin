package com.admin.server.platform.config.application.impl;
import lombok.RequiredArgsConstructor;

import com.admin.server.platform.config.infrastructure.persistence.po.LoginLogDO;
import com.admin.server.platform.config.infrastructure.persistence.mapper.LoginLogMapper;
import com.admin.server.platform.config.application.LoginLogService;
import com.admin.server.platform.config.api.AuditScopePort;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import jakarta.annotation.Resource;

@Slf4j
@Service
@RequiredArgsConstructor
public class LoginLogServiceImpl implements LoginLogService {

    private final LoginLogMapper loginLogMapper;
    private final AuditScopePort auditScopePort;

    @Override
    public Page<LoginLogDO> getPage(Integer pageNo, Integer pageSize, String username, String ipaddr, Integer status) {
        Page<LoginLogDO> page = new Page<>(pageNo, pageSize);
        LambdaQueryWrapper<LoginLogDO> wrapper = new LambdaQueryWrapper<>();
        // 组织隔离：仅展示数据范围内用户的登录日志
        applyScope(wrapper);

        if (StringUtils.hasText(username)) {
            wrapper.like(LoginLogDO::getUsername, username);
        }
        if (StringUtils.hasText(ipaddr)) {
            wrapper.like(LoginLogDO::getIpaddr, ipaddr);
        }
        if (status != null) {
            wrapper.eq(LoginLogDO::getStatus, status);
        }

        wrapper.orderByDesc(LoginLogDO::getLoginTime);

        return loginLogMapper.selectPage(page, wrapper);
    }

    @Override
    public void record(LoginLogDO loginLog) {
        loginLogMapper.insert(loginLog);
    }

    @Override
    @Async
    public void recordAsync(LoginLogDO loginLog) {
        try {
            record(loginLog);
        } catch (Exception e) {
            log.error("异步写入登录日志失败 username={}", loginLog != null ? loginLog.getUsername() : null, e);
        }
    }

    @Override
    public void delete(Long id) {
        loginLogMapper.deleteById(id);
    }

    @Override
    public void clear() {
        loginLogMapper.delete(new LambdaQueryWrapper<>());
    }

    @Override
    public long countByStartTime(java.time.LocalDateTime startTime, Integer status) {
        LambdaQueryWrapper<LoginLogDO> wrapper = new LambdaQueryWrapper<>();
        if (startTime != null) {
            wrapper.ge(LoginLogDO::getLoginTime, startTime);
        }
        if (status != null) {
            wrapper.eq(LoginLogDO::getStatus, status);
        }
        return loginLogMapper.selectCount(wrapper);
    }

    @Override
    public int purgeBefore(java.time.LocalDateTime cutoff) {
        return loginLogMapper.delete(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<LoginLogDO>()
                .lt(LoginLogDO::getLoginTime, cutoff));
    }

    /**
     * 组织隔离：仅展示数据范围内用户的登录日志。
     *
     * <p>口径与原 { DataScopeService#applyCreatorScope} 完全一致：
     * selfOnly 与部门范围取并集，空部门集合退化为仅本人或空结果。</p>
     */
    private void applyScope(LambdaQueryWrapper<LoginLogDO> wrapper) {
        AuditScopePort.Scope scope = auditScopePort.currentScope();
        if (scope.isAll()) {
            return;
        }
        if (scope.isSelfOnly()) {
            if (scope.isEmpty()) {
                wrapper.eq(LoginLogDO::getUserId, scope.userId() == null ? -1L : scope.userId());
                return;
            }
            String subQuery = "SELECT id FROM sys_user WHERE deleted = 0 AND dept_id IN ("
                    + joinIds(scope.visibleDeptIds()) + ")";
            wrapper.and(w -> w.eq(LoginLogDO::getUserId, scope.userId())
                    .or().inSql(LoginLogDO::getUserId, subQuery));
            return;
        }
        if (scope.isEmpty()) {
            wrapper.eq(LoginLogDO::getUserId, -1L);
            return;
        }
        wrapper.inSql(LoginLogDO::getUserId,
                "SELECT id FROM sys_user WHERE deleted = 0 AND dept_id IN ("
                        + joinIds(scope.visibleDeptIds()) + ")");
    }

    private String joinIds(java.util.List<Long> ids) {
        return ids.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
    }
}
