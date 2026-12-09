package com.admin.server.framework.storage;

import com.admin.server.framework.security.core.service.SecurityUtils;
import com.admin.server.platform.iam.api.DataScopeFacade;
import com.admin.server.platform.iam.infrastructure.storage.AvatarStorageAccessGuard;
import com.admin.server.platform.support.infrastructure.persistence.mapper.SysFileMapper;
import com.admin.server.platform.support.infrastructure.persistence.po.SysFileDO;
import com.admin.server.platform.support.infrastructure.storage.SysFileStorageAccessGuard;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * 存储访问守卫的历史路径兼容回归测试。
 *
 * <p>覆盖历史头像 {@code images/avatar/**} 与历史文件中心裸日期路径 {@code yyyy/MM/dd/**}：
 * 前者登录可读，后者必须能反查 {@code sys_file} 记录才放行，无记录或已删除一律 Fail-Closed。</p>
 */
class StorageAccessGuardTest {

    @Test
    @DisplayName("历史头像 images/avatar/yyyy/MM/dd 由头像守卫认领，登录用户可读")
    void legacyAvatarPathIsReadableForLoggedInUser() {
        AvatarStorageAccessGuard guard = new AvatarStorageAccessGuard();
        String legacyKey = "images/avatar/2026/09/05/9b946c93408f4f43988566d0baa89b2c.jpg";

        assertTrue(guard.supports(legacyKey), "历史头像路径必须被头像守卫认领");
        assertTrue(guard.supports("users/admin/avatar/avatar_a984940aa7b644df.jpg"), "当前头像路径仍需认领");

        try (MockedStatic<SecurityUtils> mocked = mockStatic(SecurityUtils.class)) {
            mocked.when(SecurityUtils::getLoginUserId).thenReturn(1L);
            assertTrue(guard.canRead(legacyKey));
        }
        try (MockedStatic<SecurityUtils> mocked = mockStatic(SecurityUtils.class)) {
            mocked.when(SecurityUtils::getLoginUserId).thenReturn(null);
            assertFalse(guard.canRead(legacyKey), "未登录不得读取头像");
        }
    }

    @Test
    @DisplayName("头像守卫不得认领聊天图片或其他私有路径，避免越权放行")
    void avatarGuardDoesNotClaimChatImages() {
        AvatarStorageAccessGuard guard = new AvatarStorageAccessGuard();

        assertFalse(guard.supports("images/chat/20260905/a.jpg"));
        assertFalse(guard.supports("images/avatar/not-a-date/a.jpg"));
        assertFalse(guard.supports("files/private.txt"));
    }

    @Test
    @DisplayName("历史文件中心裸日期路径需能反查 sys_file 记录，无记录 Fail-Closed")
    void legacyFileCenterPathRequiresDbRecord() {
        SysFileMapper mapper = mock(SysFileMapper.class);
        DataScopeFacade dataScope = mock(DataScopeFacade.class);
        SysFileStorageAccessGuard guard = new SysFileStorageAccessGuard(mapper, dataScope);

        String legacyKey = "2026/09/08/9ee4b3c204b243a79517cf0e9863a863.jpg";
        assertTrue(guard.supports(legacyKey), "历史文件中心裸日期路径必须被认领");
        assertTrue(guard.supports("files/images/20261027/dc09703ce5c24b48.jpg"), "新格式文件路径仍需认领");

        SysFileDO file = new SysFileDO();
        file.setDeleted(0);
        when(mapper.selectByFilePathIncludingDeleted(isNull(), eq(legacyKey))).thenReturn(file);
        when(dataScope.currentScope())
                .thenReturn(new DataScopeFacade.ScopeSnapshot(true, false, List.of(), 1L, null));

        try (MockedStatic<SecurityUtils> mocked = mockStatic(SecurityUtils.class)) {
            mocked.when(SecurityUtils::getLoginUserId).thenReturn(1L);
            assertTrue(guard.canRead(legacyKey), "有库表记录且数据范围可见时应放行");
        }

        when(mapper.selectByFilePathIncludingDeleted(isNull(), eq(legacyKey))).thenReturn(null);
        try (MockedStatic<SecurityUtils> mocked = mockStatic(SecurityUtils.class)) {
            mocked.when(SecurityUtils::getLoginUserId).thenReturn(1L);
            assertFalse(guard.canRead(legacyKey), "无库表记录必须 Fail-Closed");
        }
    }

    @Test
    @DisplayName("历史文件已逻辑删除时拒绝读取")
    void deletedLegacyFileIsRejected() {
        SysFileMapper mapper = mock(SysFileMapper.class);
        DataScopeFacade dataScope = mock(DataScopeFacade.class);
        SysFileStorageAccessGuard guard = new SysFileStorageAccessGuard(mapper, dataScope);

        String legacyKey = "2026/09/05/79b7ce8e6e5349ffbb94fdbb8f22ea6a.jpg";
        SysFileDO file = new SysFileDO();
        file.setDeleted(1);
        when(mapper.selectByFilePathIncludingDeleted(isNull(), eq(legacyKey))).thenReturn(file);

        try (MockedStatic<SecurityUtils> mocked = mockStatic(SecurityUtils.class)) {
            mocked.when(SecurityUtils::getLoginUserId).thenReturn(1L);
            assertFalse(guard.canRead(legacyKey));
        }
    }
}
