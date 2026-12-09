package com.admin.server.platform.assistant.infrastructure.storage;

import com.admin.server.framework.security.api.PermissionApi;
import com.admin.server.framework.security.core.service.SecurityUtils;
import com.admin.server.framework.storage.StorageObjectAccessGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * AI 知识库文档对象存储访问守卫。
 *
 * <p>限制 {@code ai-knowledge/**} 仅允许已登录且持有知识库查询或列表权限的账号读取源文件，
 * 避免普通已登录用户绕过业务接口直读知识库原始文件。</p>
 */
@Component
@RequiredArgsConstructor
public class AiKnowledgeStorageAccessGuard implements StorageObjectAccessGuard {

    private static final String AI_KNOWLEDGE_PREFIX = "ai-knowledge/";

    private final PermissionApi permissionApi;

    @Override
    public boolean supports(String objectName) {
        return objectName != null && objectName.startsWith(AI_KNOWLEDGE_PREFIX);
    }

    @Override
    public boolean canRead(String objectName) {
        if (SecurityUtils.getLoginUserId() == null) {
            return false;
        }
        return permissionApi.hasRead("system:ai-knowledge:query")
                || permissionApi.hasRead("system:ai-knowledge:list");
    }
}
