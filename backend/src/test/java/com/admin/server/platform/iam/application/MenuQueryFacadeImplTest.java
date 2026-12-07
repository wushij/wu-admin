package com.admin.server.platform.iam.application;

import com.admin.server.platform.iam.infrastructure.persistence.po.MenuDO;
import com.admin.server.platform.iam.application.permission.PermissionService;
import com.admin.server.testsupport.ServiceTestFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("MenuQueryFacadeImpl 单元测试")
class MenuQueryFacadeImplTest {

    private static final long USER_ID = 100L;

    @Mock
    private PermissionService permissionService;

    @InjectMocks
    private MenuQueryFacadeImpl facade;

    @Test
    @DisplayName("过滤按钮(type3)与禁用项，只保留目录/菜单")
    void listVisibleMenus_filtersButtonsAndDisabled() {
        MenuDO top = ServiceTestFixtures.menu(1L, 0L, 1, 1, "系统管理");
        MenuDO menu = ServiceTestFixtures.menu(2L, 1L, 1, 2, "用户管理");
        MenuDO button = ServiceTestFixtures.menu(4L, 2L, 1, 3, "新增用户");
        MenuDO disabled = ServiceTestFixtures.menu(5L, 1L, 0, 2, "禁用菜单");
        when(permissionService.getUserMenuList(USER_ID))
                .thenReturn(List.of(top, menu, button, disabled));

        var result = facade.listVisibleMenus(USER_ID);

        assertEquals(2, result.size());
        assertTrue(result.stream().anyMatch(m -> "系统管理".equals(m.name())));
        assertTrue(result.stream().anyMatch(m -> "用户管理".equals(m.name())));
    }

    @Test
    @DisplayName("无效 userId 返回空列表且不查询")
    void listVisibleMenus_invalidUser() {
        assertTrue(facade.listVisibleMenus(0L).isEmpty());
        assertTrue(facade.listVisibleMenus(null).isEmpty());
    }
}
