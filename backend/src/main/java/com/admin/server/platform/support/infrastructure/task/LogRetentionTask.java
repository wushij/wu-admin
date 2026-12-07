package com.admin.server.platform.support.infrastructure.task;
import lombok.RequiredArgsConstructor;

import com.admin.server.platform.support.application.monitor.ApiAccessLogService;
import com.admin.server.platform.support.application.operlog.OperLogService;
import com.admin.server.platform.config.api.LoginLogFacade;
import com.admin.server.platform.security.api.SecurityFacade;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 定期清理过期日志（保留天数可在 application.yml 配置，0 表示不自动清理）。
 *
 * <p><b>只做编排</b>：具体删除逻辑由各日志所属服务提供 {@code purgeBefore(cutoff)}，
 * 任务本身不再跨包注入 Mapper。迁移到 {@code platform} 后，这里改调各包 Facade 即可。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LogRetentionTask {

    @Value("${app.log.retention.oper-log-days:90}")
    private int operLogDays;

    @Value("${app.log.retention.login-log-days:90}")
    private int loginLogDays;

    @Value("${app.log.retention.api-access-log-days:30}")
    private int apiAccessLogDays;

    @Value("${app.log.retention.security-event-days:90}")
    private int securityEventDays;

    private final OperLogService operLogService;
    private final LoginLogFacade loginLogFacade;
    private final ApiAccessLogService apiAccessLogService;
    private final SecurityFacade securityFacade;

    /** 由 Quartz 定时任务 systemJobTask.purgeExpiredLogs 调用；也可在管理端手动执行 */
    public void purgeExpiredLogs() {
        purgeOperLogs();
        purgeLoginLogs();
        purgeApiAccessLogs();
        purgeSecurityEvents();
    }

    private void purgeOperLogs() {
        if (operLogDays <= 0) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(operLogDays);
        int removed = operLogService.purgeBefore(cutoff);
        if (removed > 0) {
            log.info("操作日志归档清理：删除 {} 条（早于 {}）", removed, cutoff);
        }
    }

    private void purgeLoginLogs() {
        if (loginLogDays <= 0) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(loginLogDays);
        int removed = loginLogFacade.purgeBefore(cutoff);
        if (removed > 0) {
            log.info("登录日志归档清理：删除 {} 条（早于 {}）", removed, cutoff);
        }
    }

    private void purgeApiAccessLogs() {
        if (apiAccessLogDays <= 0) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(apiAccessLogDays);
        int removed = apiAccessLogService.purgeBefore(cutoff);
        if (removed > 0) {
            log.info("API 访问日志归档清理：删除 {} 条（早于 {}）", removed, cutoff);
        }
    }

    private void purgeSecurityEvents() {
        if (securityEventDays <= 0) {
            return;
        }
        LocalDateTime cutoff = LocalDateTime.now().minusDays(securityEventDays);
        int removed = securityFacade.purgeSecurityEventsBefore(cutoff);
        if (removed > 0) {
            log.info("安全风控事件清理：删除 {} 条（早于 {}）", removed, cutoff);
        }
    }
}
