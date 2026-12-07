package com.admin.server.platform.assistant.application.impl;
import lombok.RequiredArgsConstructor;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.admin.server.platform.iam.api.MenuQueryFacade;
import com.admin.server.platform.iam.api.VisibleMenuDTO;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按用户权限生成轻量级菜单知识（L1 动态菜单注入）。
 *
 * <p>只依赖 {@link MenuQueryFacade} 的纯数据契约，不再直接注入
 * {@code PermissionService}、也不处理 {@code MenuDO}。</p>
 */
@Component
@RequiredArgsConstructor
public class SystemMenuKnowledgeProvider {

    /** 单个顶级菜单下最多列出的二级菜单数（防个别目录过长撑爆容量） */
    private static final int MAX_CHILDREN_PER_TOP = 12;

    private final MenuQueryFacade menuQueryFacade;

    /**
     * 生成用户可见菜单结构 Markdown（含二级明细）
     *
     * @return 形如 "- 系统管理：用户管理、角色管理、菜单管理" 的多行文本；无可见菜单时返回空串
     */
    public String buildMenuKnowledge(Long userId) {
        List<VisibleMenuDTO> menus = menuQueryFacade.listVisibleMenus(userId);
        if (menus == null || menus.isEmpty()) {
            return "";
        }
        Map<Long, List<String>> childrenByParent = new LinkedHashMap<>();
        List<VisibleMenuDTO> topLevels = new ArrayList<>();
        for (VisibleMenuDTO menu : menus) {
            long parentId = menu.parentId() == null ? 0L : menu.parentId();
            if (parentId == 0L) {
                topLevels.add(menu);
            } else {
                childrenByParent.computeIfAbsent(parentId, k -> new ArrayList<>()).add(menu.name());
            }
        }
        StringBuilder sb = new StringBuilder();
        for (VisibleMenuDTO top : topLevels) {
            sb.append("- ").append(top.name());
            List<String> children = childrenByParent.get(top.id());
            if (CollUtil.isNotEmpty(children)) {
                List<String> limited = children.size() > MAX_CHILDREN_PER_TOP
                        ? children.subList(0, MAX_CHILDREN_PER_TOP)
                        : children;
                sb.append("：").append(String.join("、", limited));
                if (children.size() > MAX_CHILDREN_PER_TOP) {
                    sb.append(" 等");
                }
            }
            sb.append('\n');
        }
        return sb.toString().trim();
    }

    /**
     * 仅顶级菜单的降级版本（容量截断时使用）
     */
    public String buildTopLevelOnly(Long userId) {
        List<VisibleMenuDTO> menus = menuQueryFacade.listVisibleMenus(userId);
        if (menus == null || menus.isEmpty()) {
            return "";
        }
        List<String> tops = new ArrayList<>();
        for (VisibleMenuDTO menu : menus) {
            long parentId = menu.parentId() == null ? 0L : menu.parentId();
            if (parentId == 0L && StrUtil.isNotBlank(menu.name())) {
                tops.add(menu.name());
            }
        }
        return tops.isEmpty() ? "" : "- " + String.join("、", tops);
    }
}
