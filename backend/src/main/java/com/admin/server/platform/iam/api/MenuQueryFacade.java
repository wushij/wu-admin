package com.admin.server.platform.iam.api;

import java.util.List;

/**
 * 菜单查询契约。
 *
 * <p>供 AI 助手等底座能力获取「当前用户可见菜单」，避免它们直接注入
 * {@code PermissionService} 并处理 {@code MenuDO}。</p>
 *
 * <p>迁移到 {@code platform/iam/api/IdentityFacade#listVisibleMenus} 后本接口合并。</p>
 */
public interface MenuQueryFacade {

    /**
     * 用户可见的目录/菜单（已过滤按钮、禁用项与失效父级）。
     */
    List<VisibleMenuDTO> listVisibleMenus(Long userId);
}
