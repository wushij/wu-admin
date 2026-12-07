package com.admin.server.platform.security.api;

import java.time.LocalDateTime;

/**
 * 安全风控契约（供兄弟上下文记录风险分、查询封禁状态与清理安全事件）。
 */
public interface SecurityFacade {

    /**
     * 记录风险分并触发处置跃迁（兼容裸 IP 主体）。
     */
    int addRisk(String principal, String ip, int delta, String eventType, String action,
                String uri, String method, String userAgent, String reason);

    int getRiskScore(String principal);

    boolean isBlocked(String ip);

    void unblockPrincipal(String principal, boolean resetRisk);

    /** 清理指定时间之前的安全事件，返回删除条数 */
    int purgeSecurityEventsBefore(LocalDateTime cutoff);
}
