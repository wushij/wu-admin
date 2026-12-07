package com.admin.server.platform.assistant.application.impl;

import com.admin.server.platform.iam.api.MenuQueryFacade;
import com.admin.server.platform.iam.api.VisibleMenuDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("SystemMenuKnowledgeProvider 单元测试")
class SystemMenuKnowledgeProviderTest {

    private static final long USER_ID = 100L;

    @Mock
    private MenuQueryFacade menuQueryFacade;

    @InjectMocks
    private SystemMenuKnowledgeProvider provider;

    @Test
    @DisplayName("buildMenuKnowledge：顶级带二级明细")
    void buildMenuKnowledge_topWithChildren() {
        when(menuQueryFacade.listVisibleMenus(USER_ID)).thenReturn(List.of(
                new VisibleMenuDTO(1L, 0L, "系统管理", 1),
                new VisibleMenuDTO(2L, 1L, "用户管理", 2),
                new VisibleMenuDTO(3L, 1L, "角色管理", 2)));

        String result = provider.buildMenuKnowledge(USER_ID);

        assertTrue(result.contains("系统管理"));
        assertTrue(result.contains("用户管理"));
        assertTrue(result.contains("角色管理"));
    }

    @Test
    @DisplayName("buildTopLevelOnly：仅输出顶级菜单名")
    void buildTopLevelOnly_onlyTops() {
        when(menuQueryFacade.listVisibleMenus(USER_ID)).thenReturn(List.of(
                new VisibleMenuDTO(1L, 0L, "系统管理", 1),
                new VisibleMenuDTO(10L, 0L, "监控中心", 1),
                new VisibleMenuDTO(2L, 1L, "用户管理", 2)));

        String result = provider.buildTopLevelOnly(USER_ID);

        assertTrue(result.contains("系统管理"));
        assertTrue(result.contains("监控中心"));
        assertFalse(result.contains("用户管理"), "顶级降级版不应含二级菜单");
    }

    @Test
    @DisplayName("空/无效 userId 返回空串")
    void invalidUser_returnsEmpty() {
        when(menuQueryFacade.listVisibleMenus(any())).thenReturn(List.of());

        assertEquals("", provider.buildMenuKnowledge(0L));
        assertEquals("", provider.buildMenuKnowledge(null));
        assertEquals("", provider.buildTopLevelOnly(-1L));
    }

    @Test
    @DisplayName("无可见菜单返回空串")
    void noVisibleMenu_returnsEmpty() {
        when(menuQueryFacade.listVisibleMenus(USER_ID)).thenReturn(List.of());
        assertEquals("", provider.buildMenuKnowledge(USER_ID));
    }
}
