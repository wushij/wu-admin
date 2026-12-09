package com.admin.server.platform.support.infrastructure.storage;

import com.admin.server.common.exception.BusinessException;
import com.admin.server.framework.config.DynamicConfigProvider;
import com.admin.server.framework.security.api.PermissionApi;
import com.admin.server.framework.security.core.service.SecurityUtils;
import com.admin.server.framework.storage.LocalFileStorage;
import com.admin.server.framework.storage.RoutingFileStorageService;
import com.admin.server.framework.storage.StorageFileController;
import com.admin.server.platform.assistant.infrastructure.storage.AiKnowledgeStorageAccessGuard;
import com.admin.server.platform.iam.api.DataScopeFacade;
import com.admin.server.platform.iam.infrastructure.storage.AvatarStorageAccessGuard;
import com.admin.server.platform.support.application.file.impl.SysFileServiceImpl;
import com.admin.server.platform.support.infrastructure.persistence.mapper.SysFileGroupMapper;
import com.admin.server.platform.support.infrastructure.persistence.mapper.SysFileMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.servlet.HandlerMapping;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("私有存储守卫 Fail-Closed、多业务权限控制与上传前缀限制测试")
class StorageGuardsAndUploadPathTest {

    @Test
    @DisplayName("StorageFileController 对无守卫匹配的私有前缀执行 Fail-Closed 拒绝 403")
    void storageFileControllerDeniesUnmatchedPrivatePathsFailClosed() {
        RoutingFileStorageService routing = mock(RoutingFileStorageService.class);
        when(routing.isAllowedBucket("wu-admin")).thenReturn(true);
        StorageFileController controller = new StorageFileController(routing, List.of());

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/storage/files/wu-admin/ai-knowledge/1/doc.pdf");
        req.setAttribute(HandlerMapping.PATH_WITHIN_HANDLER_MAPPING_ATTRIBUTE,
                "/api/storage/files/wu-admin/ai-knowledge/1/doc.pdf");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        controller.getStorageFile("wu-admin", req, resp);

        assertEquals(HttpServletResponse.SC_FORBIDDEN, resp.getStatus());
    }

    @Test
    @DisplayName("AvatarStorageAccessGuard 仅对登录用户放行头像目录，拒绝未登录及 users/ 下非头像子路径")
    void avatarGuardChecksLoginAndExactAvatarPattern() {
        AvatarStorageAccessGuard guard = new AvatarStorageAccessGuard();

        assertTrue(guard.supports("users/admin/avatar/avatar_123.png"));
        assertFalse(guard.supports("users/admin/secret/token.txt"));
        assertFalse(guard.supports("users/admin/avatar/nested/evil.png"));

        try (MockedStatic<SecurityUtils> utils = mockStatic(SecurityUtils.class)) {
            utils.when(SecurityUtils::getLoginUserId).thenReturn(null);
            assertFalse(guard.canRead("users/admin/avatar/avatar_123.png"));

            utils.when(SecurityUtils::getLoginUserId).thenReturn(1L);
            assertTrue(guard.canRead("users/admin/avatar/avatar_123.png"));
        }
    }

    @Test
    @DisplayName("AiKnowledgeStorageAccessGuard 禁止无知识库查询/列表权限的普通已登录用户直读知识库源文件")
    void aiKnowledgeGuardRequiresPermission() {
        PermissionApi permissionApi = mock(PermissionApi.class);
        AiKnowledgeStorageAccessGuard guard = new AiKnowledgeStorageAccessGuard(permissionApi);

        assertTrue(guard.supports("ai-knowledge/12/abcd_manual.pdf"));
        assertFalse(guard.supports("files/documents/a.pdf"));

        try (MockedStatic<SecurityUtils> utils = mockStatic(SecurityUtils.class)) {
            utils.when(SecurityUtils::getLoginUserId).thenReturn(2L);
            when(permissionApi.hasRead("system:ai-knowledge:query")).thenReturn(false);
            when(permissionApi.hasRead("system:ai-knowledge:list")).thenReturn(false);
            assertFalse(guard.canRead("ai-knowledge/12/abcd_manual.pdf"));

            when(permissionApi.hasRead("system:ai-knowledge:query")).thenReturn(true);
            assertTrue(guard.canRead("ai-knowledge/12/abcd_manual.pdf"));
        }
    }

    @Test
    @DisplayName("SysFileStorageAccessGuard 默认关闭未入库历史聊天路径回退放行")
    void sysFileGuardDisablesLegacyChatFallbackByDefault() {
        SysFileMapper mapper = mock(SysFileMapper.class);
        DataScopeFacade scopeFacade = mock(DataScopeFacade.class);
        SysFileStorageAccessGuard guard = new SysFileStorageAccessGuard(mapper, scopeFacade);
        when(mapper.selectByFilePathIncludingDeleted("wu-admin", "images/chat/20261208/a.png"))
                .thenReturn(null);

        try (MockedStatic<SecurityUtils> utils = mockStatic(SecurityUtils.class)) {
            utils.when(SecurityUtils::getLoginUserId).thenReturn(2L);
            assertFalse(guard.canRead("wu-admin", "images/chat/20261208/a.png"));
        }
    }

    @Test
    @DisplayName("SysFileServiceImpl 禁止自定义 path 上传到非 files/ 前缀或 files/chat 目录")
    void sysFileUploadRejectsDisallowedCustomPaths() {
        LocalFileStorage localStorage = mock(LocalFileStorage.class);
        SysFileServiceImpl fileService = new SysFileServiceImpl(
                localStorage,
                mock(RoutingFileStorageService.class),
                mock(DataScopeFacade.class),
                mock(DynamicConfigProvider.class),
                mock(SysFileGroupMapper.class));
        MockMultipartFile file = new MockMultipartFile(
                "file", "doc.txt", "text/plain", "hello".getBytes(StandardCharsets.UTF_8));

        for (String illegalPath : new String[]{
                "ai-knowledge/1",
                "users/admin/avatar",
                "tickets/99",
                "files/chat/hack",
                "public/evil"
        }) {
            assertThrows(BusinessException.class,
                    () -> fileService.upload(file, illegalPath, null),
                    "应当拒绝非法自定义上传路径: " + illegalPath);
        }
    }
}
