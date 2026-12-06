package com.admin.server.modules.system.service.auth.impl;

import com.admin.server.common.exception.BusinessException;
import com.admin.server.modules.system.api.auth.vo.LoginReqVO;
import com.admin.server.modules.system.api.auth.vo.RegisterReqVO;
import com.admin.server.modules.system.api.auth.vo.SmsCodeReqVO;
import com.admin.server.modules.system.dal.dataobject.user.UserDO;
import com.admin.server.modules.system.dal.mysql.permission.RoleMapper;
import com.admin.server.modules.system.dal.mysql.user.UserMapper;
import com.admin.server.modules.ticket.service.approval.RegisterApprovalService;
import com.admin.server.modules.system.service.auth.LoginLockService;
import com.admin.server.modules.system.service.auth.SliderCaptchaService;
import com.admin.server.modules.system.service.config.SystemConfigHelper;
import com.admin.server.modules.system.service.loginlog.LoginLogService;
import com.admin.server.modules.infra.service.monitor.OnlineUserService;
import com.admin.server.modules.system.service.permission.PermissionService;
import com.admin.server.modules.trade.framework.sms.AliyunDypnsSmsVerifyService;
import com.admin.server.modules.trade.framework.sms.SmsServiceFactory;
import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.admin.server.framework.security.core.service.TokenService;
import com.admin.server.testsupport.MybatisLambdaTestBase;
import com.admin.server.testsupport.MybatisMockMatchers;
import com.admin.server.testsupport.ServiceTestFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("AuthServiceImpl 单元测试")
class AuthServiceImplTest extends MybatisLambdaTestBase {

    @Mock
    private UserMapper userMapper;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private TokenService tokenService;
    @Mock
    private PermissionService permissionService;
    @Mock
    private RedissonClient redissonClient;
    @Mock
    private RoleMapper roleMapper;
    @Mock
    private LoginLogService loginLogService;
    @Mock
    private OnlineUserService onlineUserService;
    @Mock
    private SystemConfigHelper systemConfigHelper;
    @Mock
    private RegisterApprovalService registerApprovalService;
    @Mock
    private SmsServiceFactory smsServiceFactory;
    @Mock
    private AliyunDypnsSmsVerifyService aliyunDypnsSmsVerifyService;
    @Mock
    private LoginLockService loginLockService;
    @Mock
    private SliderCaptchaService sliderCaptchaService;
    @Mock
    private com.admin.server.framework.security.core.service.VerificationCodeGuard verificationCodeGuard;
    @Mock
    private com.admin.server.framework.security.core.crypto.BlindIndexService blindIndexService;
    @Mock
    private com.admin.server.framework.security.core.crypto.Sm3PasswordEncoder sm3PasswordEncoder;

    @InjectMocks
    private AuthServiceImpl authService;

    @BeforeEach
    void stubCommonLoginGuards() {
        when(systemConfigHelper.getLoginPerIpMinute()).thenReturn(0);
        when(systemConfigHelper.isCaptchaEnabled()).thenReturn(false);
        when(loginLockService.checkLoginLockMessage(anyString(), anyString())).thenReturn(null);

        // 口令编码器：测试里存储值视为合法格式且无需升级，避免走真实 SM3-KDF 计算
        when(sm3PasswordEncoder.isSupportedFormat(anyString())).thenReturn(true);
        when(sm3PasswordEncoder.isNeedUpgrade(anyString())).thenReturn(false);

        RAtomicLong counter = mock(RAtomicLong.class);
        when(counter.incrementAndGet()).thenReturn(1L);
        when(redissonClient.getAtomicLong(anyString())).thenReturn(counter);

        @SuppressWarnings("unchecked")
        RBucket<Object> bucket = mock(RBucket.class);
        when(bucket.get()).thenReturn(null);
        when(redissonClient.getBucket(anyString())).thenReturn(bucket);
    }

    @Test
    @DisplayName("loginByAccount：停用账号拒绝登录")
    void loginByAccount_disabledUserRejected() {
        LoginReqVO req = loginReq("alice", "secret");
        UserDO user = ServiceTestFixtures.user(1L, "alice", 0);
        when(userMapper.selectOne(MybatisMockMatchers.anyLambdaQueryWrapper())).thenReturn(user);
        when(passwordEncoder.matches("secret", user.getPassword())).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.loginByAccount(req, "127.0.0.1", "JUnit"));

        assertEquals(403, ex.getCode());
        assertTrue(ex.getMessage().contains("停用"));
        verify(loginLogService).recordAsync(any());
    }

    @Test
    @DisplayName("loginByAccount：密码错误返回统一提示")
    void loginByAccount_wrongPassword() {
        LoginReqVO req = loginReq("alice", "wrong");
        UserDO user = ServiceTestFixtures.user(1L, "alice", 1);
        when(userMapper.selectOne(MybatisMockMatchers.anyLambdaQueryWrapper())).thenReturn(user);
        when(passwordEncoder.matches("wrong", user.getPassword())).thenReturn(false);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.loginByAccount(req, "127.0.0.1", "JUnit"));

        assertEquals(400, ex.getCode());
        assertEquals("账号或密码错误", ex.getMessage());
    }

    @Test
    @DisplayName("loginByAccount：账号被锁定时拒绝登录")
    void loginByAccount_lockedAccountRejected() {
        LoginReqVO req = loginReq("alice", "secret");
        when(loginLockService.checkLoginLockMessage("alice", "127.0.0.1"))
                .thenReturn("账号已被临时锁定，请2分钟后再试");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.loginByAccount(req, "127.0.0.1", "JUnit"));

        assertEquals(429, ex.getCode());
        assertTrue(ex.getMessage().contains("锁定"));
    }

    @Test
    @DisplayName("loginByAccount：成功登录返回用户信息（Token 写入 Cookie）")
    void loginByAccount_success() {
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            SaSession session = mock(SaSession.class);
            stp.when(StpUtil::getSession).thenReturn(session);

            LoginReqVO req = loginReq("alice", "secret");
            UserDO user = ServiceTestFixtures.user(1L, "alice", 1);
            when(userMapper.selectOne(MybatisMockMatchers.anyLambdaQueryWrapper())).thenReturn(user);
            when(passwordEncoder.matches("secret", user.getPassword())).thenReturn(true);
            when(tokenService.createToken(1L, "alice")).thenReturn("token-abc");

            Map<String, Object> result = authService.loginByAccount(req, "127.0.0.1", "JUnit");

            assertNull(result.get("token"));
            assertEquals(1L, result.get("userId"));
            assertEquals("alice", result.get("username"));
            verify(tokenService).createToken(1L, "alice");
            verify(onlineUserService).recordLoginSession(eq(1L), eq("alice"), any(), eq("127.0.0.1"), eq("JUnit"));
            verify(loginLogService).record(any());
        }
    }

    @Test
    @DisplayName("register：用户名已存在")
    void register_usernameExists() {
        when(systemConfigHelper.isRegisterEnabled()).thenReturn(true);
        when(systemConfigHelper.getRegisterPerIpMinute()).thenReturn(0);
        when(systemConfigHelper.getRegisterMinPasswordLength()).thenReturn(6);
        when(systemConfigHelper.isRegisterCaptchaEnabled()).thenReturn(false);
        when(userMapper.selectByUsernameRaw("bob")).thenReturn(ServiceTestFixtures.user(1L, "bob", 1));

        RegisterReqVO req = new RegisterReqVO();
        req.setUsername("bob");
        req.setPassword("secret123");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.register(req, "127.0.0.1"));

        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("已存在"));
    }

    @Test
    @DisplayName("register：成功注册无需审核")
    void register_success() {
        when(systemConfigHelper.isRegisterEnabled()).thenReturn(true);
        when(systemConfigHelper.getRegisterPerIpMinute()).thenReturn(0);
        when(systemConfigHelper.getRegisterMinPasswordLength()).thenReturn(6);
        when(systemConfigHelper.isRegisterCaptchaEnabled()).thenReturn(false);
        when(systemConfigHelper.isRegisterNeedAudit()).thenReturn(false);
        when(systemConfigHelper.getRegisterDefaultRoleCode()).thenReturn("default");
        when(userMapper.selectByUsernameRaw("bob")).thenReturn(null);
        when(passwordEncoder.encode("secret123")).thenReturn("$2a$enc");
        when(roleMapper.selectOne(MybatisMockMatchers.anyLambdaQueryWrapper())).thenReturn(null);
        doAnswer(inv -> {
            UserDO u = inv.getArgument(0);
            u.setId(10L);
            return 1;
        }).when(userMapper).insert(any(UserDO.class));

        RegisterReqVO req = new RegisterReqVO();
        req.setUsername("bob");
        req.setPassword("secret123");

        assertFalse(authService.register(req, "127.0.0.1"));
        verify(userMapper).insert(argThat((UserDO u) -> u.getStatus() == 1));
        verify(registerApprovalService, never()).createOnRegister(any());
    }

    @Test
    @DisplayName("loginBySms：手机号未绑定账号")
    void loginBySms_phoneNotBound() {
        when(systemConfigHelper.isSmsLoginEnabled()).thenReturn(true);
        when(systemConfigHelper.isSmsEnabled()).thenReturn(true);
        when(userMapper.selectOne(MybatisMockMatchers.anyLambdaQueryWrapper())).thenReturn(null);

        LoginReqVO req = new LoginReqVO();
        req.setPhone("13800138000");
        req.setCode("123456");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.loginBySms(req, "127.0.0.1", "JUnit"));

        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("未绑定"));
    }

    @Test
    @DisplayName("loginBySms：验证码正确时登录成功")
    void loginBySms_success() {
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            SaSession session = mock(SaSession.class);
            stp.when(StpUtil::getSession).thenReturn(session);

            when(systemConfigHelper.isSmsLoginEnabled()).thenReturn(true);
            when(systemConfigHelper.isSmsEnabled()).thenReturn(true);
            when(systemConfigHelper.isAliyunAuthSmsProvider()).thenReturn(false);

            UserDO user = ServiceTestFixtures.user(1L, "alice", 1);
            user.setMobile("13800138000");
            // 手机号登录走盲索引查询，需让候选哈希非空，否则 findUserByMobile 会提前返回 null
            when(blindIndexService.generateCandidates(anyString())).thenReturn(java.util.List.of("hash-13800138000"));
            when(userMapper.selectOne(MybatisMockMatchers.anyLambdaQueryWrapper())).thenReturn(user);

            @SuppressWarnings("unchecked")
            RBucket<Object> smsBucket = mock(RBucket.class);
            when(smsBucket.get()).thenReturn("123456");
            when(redissonClient.getBucket(contains("sms:login:"))).thenReturn(smsBucket);

            when(tokenService.createToken(1L, "alice")).thenReturn("sms-token");

            LoginReqVO req = new LoginReqVO();
            req.setPhone("13800138000");
            req.setCode("123456");

            Map<String, Object> result = authService.loginBySms(req, "127.0.0.1", "JUnit");

            assertNull(result.get("token"));
            verify(smsBucket).delete();
        }
    }

    @Test
    @DisplayName("sendSmsCode：发送间隔过短触发 429")
    void sendSmsCode_rateLimited() {
        when(systemConfigHelper.isSmsEnabled()).thenReturn(true);
        when(systemConfigHelper.isSmsLoginEnabled()).thenReturn(true);
        when(systemConfigHelper.getSmsPerIpMinute()).thenReturn(0);
        when(systemConfigHelper.getSmsPerIpDaily()).thenReturn(0);
        when(systemConfigHelper.getSmsPerPhoneDaily()).thenReturn(0);
        when(systemConfigHelper.getSmsSendIntervalSeconds()).thenReturn(60);

        @SuppressWarnings("unchecked")
        RBucket<Object> intervalBucket = mock(RBucket.class);
        when(intervalBucket.isExists()).thenReturn(true);
        when(redissonClient.getBucket(contains("sms:limit:"))).thenReturn(intervalBucket);

        SmsCodeReqVO req = new SmsCodeReqVO();
        req.setPhone("13800138000");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.sendSmsCode(req, "10.0.0.1"));

        assertEquals(429, ex.getCode());
        assertTrue(ex.getMessage().contains("频繁"));
    }

    @Test
    @DisplayName("loginByAccount：IP 限流触发 429")
    void loginByAccount_rateLimited() {
        when(systemConfigHelper.getLoginPerIpMinute()).thenReturn(5);
        RAtomicLong counter = mock(RAtomicLong.class);
        when(counter.incrementAndGet()).thenReturn(6L);
        when(redissonClient.getAtomicLong(contains("auth:rl:login"))).thenReturn(counter);

        LoginReqVO req = loginReq("alice", "secret");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.loginByAccount(req, "10.0.0.1", "JUnit"));

        assertEquals(429, ex.getCode());
        assertTrue(ex.getMessage().contains("频繁"));
    }

    private static LoginReqVO loginReq(String username, String password) {
        LoginReqVO req = new LoginReqVO();
        req.setUsername(username);
        req.setPassword(password);
        return req;
    }
}