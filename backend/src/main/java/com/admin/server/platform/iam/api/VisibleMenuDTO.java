package com.admin.server.platform.iam.api;

/**
 * 用户可见菜单摘要。
 *
 * <p>只暴露渲染与提示词需要的字段，不把 {@code MenuDO} 泄露给消费方。</p>
 */
public record VisibleMenuDTO(Long id,
                             Long parentId,
                             String name,
                             Integer type) {
}
