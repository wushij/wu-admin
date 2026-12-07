package com.admin.server.platform.iam.application.auth.impl;

import com.admin.server.common.exception.BusinessException;
import com.admin.server.platform.iam.interfaces.vo.ChangePasswordReqVO;
import com.admin.server.platform.iam.interfaces.vo.ProfileMobileBindReqVO;
import com.admin.server.platform.iam.interfaces.vo.ProfileUpdateReqVO;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.DeptMapper;
import com.admin.server.platform.config.api.LoginLogFacade;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.RoleMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.PostMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserPostMapper;
import com.admin.server.platform.iam.application.auth.ProfileSmsMobileBindService;
import com.admin.server.platform.iam.application.auth.ProfileSmsPasswordService;
import com.admin.server.platform.config.api.AuthConfigPort;
import com.admin.server.platform.iam.application.permission.PermissionService;
import com.admin.server.testsupport.MybatisLambdaTestBase;
import com.admin.server.testsupport.MybatisMockMatchers;
import com.admin.server.testsupport.ServiceTestFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProfileServiceImpl 单元测试")
class ProfileServiceImplTest extends MybatisLambdaTestBase {

    private static final long USER_ID = 1L;

    @Mock
    private UserMapper userMapper;
    @Mock
    private DeptMapper deptMapper;
    @Mock
    private RoleMapper roleMapper;
    @Mock
    private PostMapper postMapper;
    @Mock
    private UserPostMapper userPostMapper;
    @Mock
    private LoginLogFacade loginLogFacade;
    @Mock
    private PermissionService permissionService;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuthConfigPort authConfigPort;
    @Mock
    private ProfileSmsPasswordService profileSmsPasswordService;
    @Mock
    private ProfileSmsMobileBindService profileSmsMobileBindService;
    @Mock
    private com.admin.server.framework.security.core.crypto.BlindIndexService blindIndexService;

    @InjectMocks
    private ProfileServiceImpl profileService;

    @BeforeEach
    void stubPasswordDecryption() {
        // 未加密口令原样返回；SM2 密文场景由 AuthServiceImpl 测试覆盖。
        // 多数用例不会走到解密分支，使用 lenient 避免严格模式判定为多余桩。
        lenient().when(authConfigPort.decryptPasswordIfEncrypted(anyString()))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("getProfile：用户不存在抛 404")
    void getProfile_userNotFound() {
        when(userMapper.selectById(USER_ID)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> profileService.getProfile(USER_ID));

        assertEquals(404, ex.getCode());
    }

    @Test
    @DisplayName("getProfile：返回基本资料字段")
    void getProfile_returnsBasicFields() {
        UserDO user = ServiceTestFixtures.user(USER_ID, "alice", 1);
        when(userMapper.selectById(USER_ID)).thenReturn(user);
        when(authConfigPort.getRegisterMinPasswordLength()).thenReturn(6);
        when(permissionService.getUserRoleIdListByUserId(USER_ID)).thenReturn(Collections.emptySet());
        when(userPostMapper.selectPostIdsByUserId(USER_ID)).thenReturn(Collections.emptyList());
        when(loginLogFacade.getLatestSuccessByUser(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(null);

        Map<String, Object> profile = profileService.getProfile(USER_ID);

        assertEquals(USER_ID, profile.get("userId"));
        assertEquals("alice", profile.get("username"));
        assertEquals(6, profile.get("minPasswordLength"));
    }

    @Test
    @DisplayName("updateProfile：邮箱已被占用抛 400")
    void updateProfile_duplicateEmail() {
        UserDO user = ServiceTestFixtures.user(USER_ID, "alice", 1);
        UserDO other = ServiceTestFixtures.user(2L, "bob", 1);
        other.setEmail("dup@test.com");
        when(userMapper.selectById(USER_ID)).thenReturn(user);
        when(userMapper.selectOne(MybatisMockMatchers.anyLambdaQueryWrapper())).thenReturn(other);

        ProfileUpdateReqVO req = new ProfileUpdateReqVO();
        req.setEmail("dup@test.com");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> profileService.updateProfile(USER_ID, req));

        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("邮箱"));
        verify(userMapper, never()).updateById(any(UserDO.class));
    }

    @Test
    @DisplayName("changePassword：原密码不正确")
    void changePassword_wrongOldPassword() {
        UserDO user = ServiceTestFixtures.user(USER_ID, "alice", 1);
        when(authConfigPort.getRegisterMinPasswordLength()).thenReturn(6);
        when(userMapper.selectById(USER_ID)).thenReturn(user);
        when(passwordEncoder.matches("wrong", user.getPassword())).thenReturn(false);

        ChangePasswordReqVO req = new ChangePasswordReqVO();
        req.setOldPassword("wrong");
        req.setNewPassword("newpass1");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> profileService.changePassword(USER_ID, req));

        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("原密码"));
    }

    @Test
    @DisplayName("changePassword：成功更新密码")
    void changePassword_success() {
        UserDO user = ServiceTestFixtures.user(USER_ID, "alice", 1);
        when(authConfigPort.getRegisterMinPasswordLength()).thenReturn(6);
        when(userMapper.selectById(USER_ID)).thenReturn(user);
        when(passwordEncoder.matches("oldpass", user.getPassword())).thenReturn(true);
        when(passwordEncoder.encode("newpass1")).thenReturn("$2a$10$new");

        ChangePasswordReqVO req = new ChangePasswordReqVO();
        req.setOldPassword("oldpass");
        req.setNewPassword("newpass1");

        profileService.changePassword(USER_ID, req);

        verify(userMapper).updateById(argThat((UserDO u) -> "$2a$10$new".equals(u.getPassword())));
    }

    @Test
    @DisplayName("bindMobile：短信验证失败抛 400")
    void bindMobile_smsError() {
        UserDO user = ServiceTestFixtures.user(USER_ID, "alice", 1);
        when(userMapper.selectById(USER_ID)).thenReturn(user);
        when(profileSmsMobileBindService.bindMobile(eq(USER_ID), eq(user), anyString(), anyString()))
                .thenReturn("验证码错误");

        ProfileMobileBindReqVO req = new ProfileMobileBindReqVO();
        req.setMobile("13800138000");
        req.setSmsCode("000000");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> profileService.bindMobile(USER_ID, req));

        assertEquals(400, ex.getCode());
        verify(userMapper, never()).updateById(any(UserDO.class));
    }
}
