package com.admin.server.platform.iam.application.user.impl;

import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.common.exception.BusinessException;
import com.admin.server.framework.security.core.crypto.BlindIndexService;
import com.admin.server.platform.config.api.LoginLogFacade;
import com.admin.server.platform.iam.application.auth.LoginLockService;
import com.admin.server.platform.iam.application.dept.DeptService;
import com.admin.server.platform.iam.application.permission.DataScopeService;
import com.admin.server.platform.iam.application.permission.PermissionService;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.DeptMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.PostMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserPostMapper;
import com.admin.server.platform.iam.application.user.dto.UserView;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.admin.server.testsupport.MybatisLambdaTestBase;
import com.admin.server.testsupport.ServiceTestFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserQueryServiceImpl 单元测试")
class UserQueryServiceImplTest extends MybatisLambdaTestBase {

    @Mock
    private UserMapper userMapper;
    @Mock
    private DeptMapper deptMapper;
    @Mock
    private UserPostMapper userPostMapper;
    @Mock
    private PostMapper postMapper;
    @Mock
    private PermissionService permissionService;
    @Mock
    private DataScopeService dataScopeService;
    @Mock
    private DeptService deptService;
    @Mock
    private LoginLockService loginLockService;
    @Mock
    private LoginLogFacade loginLogFacade;
    @Mock
    private BlindIndexService blindIndexService;

    @InjectMocks
    private UserQueryServiceImpl userQueryService;

    @Test
    @DisplayName("getUserList：空集合直接返回空列表，不查询数据库")
    void getUserList_empty_returnsEmpty() {
        assertTrue(userQueryService.getUserList(null).isEmpty());
        assertTrue(userQueryService.getUserList(List.of()).isEmpty());
        verifyNoInteractions(userMapper);
    }

    @Test
    @DisplayName("getUserListByDeptIds：空集合直接返回空列表")
    void getUserListByDeptIds_empty_returnsEmpty() {
        assertTrue(userQueryService.getUserListByDeptIds(null).isEmpty());
        assertTrue(userQueryService.getUserListByDeptIds(List.of()).isEmpty());
        verifyNoInteractions(userMapper);
    }

    @Test
    @DisplayName("getUserForDisplay：id 为空返回 null")
    void getUserForDisplay_null_returnsNull() {
        assertNull(userQueryService.getUserForDisplay(null));
        verifyNoInteractions(userMapper);
    }

    @Test
    @DisplayName("searchUsersByKeyword：空白关键词返回空列表")
    void searchUsersByKeyword_blank_returnsEmpty() {
        assertTrue(userQueryService.searchUsersByKeyword(null).isEmpty());
        assertTrue(userQueryService.searchUsersByKeyword("   ").isEmpty());
        verifyNoInteractions(userMapper);
    }

    @Test
    @DisplayName("listUsersByUsernamesOrNicknames：空集合返回空列表")
    void listUsersByUsernamesOrNicknames_empty_returnsEmpty() {
        assertTrue(userQueryService.listUsersByUsernamesOrNicknames(null).isEmpty());
        assertTrue(userQueryService.listUsersByUsernamesOrNicknames(List.of()).isEmpty());
        verifyNoInteractions(userMapper);
    }

    @Test
    @DisplayName("getDetail：用户不存在或不可见时抛 403")
    void getDetail_notFound_throws403() {
        when(userMapper.selectOne(any())).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class, () -> userQueryService.getDetail(1L));

        assertEquals(403, ex.getCode());
        assertEquals("无权查看该用户", ex.getMessage());
    }

    @Test
    @DisplayName("getRoleIds：校验可见性后返回角色 ID")
    void getRoleIds_returnsPermissionRoles() {
        UserDO user = ServiceTestFixtures.user(1L, "alice", 1);
        when(userMapper.selectById(1L)).thenReturn(user);
        when(dataScopeService.isUserVisible(1L)).thenReturn(true);
        when(permissionService.getUserRoleIdListByUserId(1L)).thenReturn(Set.of(2L, 3L));

        Set<Long> roleIds = userQueryService.getRoleIds(1L);

        assertEquals(Set.of(2L, 3L), roleIds);
    }

    @Test
    @DisplayName("page：手机号无法生成盲索引时返回空页")
    void page_mobileWithoutBlindIndex_returnsEmptyPage() {
        PageParam pageParam = new PageParam();
        pageParam.setPageNo(1);
        pageParam.setPageSize(10);
        when(blindIndexService.generateCandidates("!!!")).thenReturn(List.of());

        PageResult<UserView> result = userQueryService.page(pageParam, null, null, "!!!", null, null, null, null);

        assertTrue(result.getList().isEmpty());
        assertEquals(0L, result.getTotal());
        verify(userMapper, never()).selectPage(any(), any());
    }
}
