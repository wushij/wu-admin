package com.admin.server.business.workorder.application.port;

import java.util.List;

/**
 * 审批配置端口。
 *
 * <p>用于读取「注册审核人」配置。由 {@code ApprovalConfigClient} 实现，
 * 过渡期调用旧 {@code SystemConfigHelper}；第 2 阶段改为 {@code platform/config/api/ConfigFacade}。</p>
 */
public interface ApprovalConfigPort {

    /**
     * 系统配置的注册审核人用户 ID 列表，按配置顺序返回。
     */
    List<Long> registerAuditorUserIds();
}
