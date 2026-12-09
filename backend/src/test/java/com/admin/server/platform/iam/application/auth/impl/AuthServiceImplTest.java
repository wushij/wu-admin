package com.admin.server.platform.iam.application.auth.impl;

import com.admin.server.common.exception.BusinessException;
import com.admin.server.platform.iam.interfaces.vo.LoginReqVO;
import com.admin.server.platform.iam.interfaces.vo.RegisterReqVO;
import com.admin.server.platform.iam.interfaces.vo.SmsCodeReqVO;
import com.admin.server.platform.iam.interfaces.vo.SmsCodeVerifyReqVO;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.RoleMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserMapper;
import com.admin.server.platform.iam.application.auth.LoginLockService;
import com.admin.server.platform.iam.application.auth.SliderCaptchaService;
import com.admin.server.platform.config.api.AuthConfigPort;
import com.admin.server.platform.config.api.LoginLogFacade;
import com.admin.server.platform.support.api.OnlineUserFacade;
import com.admin.server.platform.iam.application.permission.PermissionService;
import com.admin.server.platform.messaging.api.SmsFacade;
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
    private LoginLogFacade loginLogFacade;
    @Mock
    private OnlineUserFacade onlineUserFacade;
    @Mock
    private AuthConfigPort authConfigPort;
    @Mock
    private SmsFacade smsFacade;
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
    @Mock
    private com.admin.server.shared.domain.event.DomainEventPublisher eventPublisher;
    @Mock
    private com.admin.server.platform.messaging.api.EmailFacade emailFacade;
    @Mock
    private com.admin.server.framework.security.core.service.SessionKeyManager sessionKeyManager;
    @Mock
    private com.admin.server.platform.security.api.SecurityFacade securityFacade;

    /**
     * 生产类已改为构造器注入。此处显式构造而不是用 {@code @InjectMocks}：
     * {@link com.admin.server.framework.security.core.crypto.Sm3PasswordEncoder} 同时实现了
     * {@link PasswordEncoder}，Mockito 按类型解析构造参数时无法区分两个 mock，
     * 会把 sm3PasswordEncoder 注入到 passwordEncoder 形参，导致密码校验必然失败。
     */
    private AuthServiceImpl authService;

    @BeforeEach
    void stubCommonLoginGuards() {
        authService = new AuthServiceImpl(
                userMapper,
                passwordEncoder,
                tokenService,
                permissionService,
                redissonClient,
                roleMapper,
                loginLogFacade,
                onlineUserFacade,
                authConfigPort,
                eventPublisher,
                smsFacade,
                loginLockService,
                sliderCaptchaService,
                emailFacade,
                verificationCodeGuard,
                blindIndexService,
                sm3PasswordEncoder,
                sessionKeyManager,
                securityFacade);

        when(securityFacade.isPrincipalBlocked(anyString())).thenReturn(false);

        when(authConfigPort.getLoginPerIpMinute()).thenReturn(0);
        when(authConfigPort.isCaptchaEnabled()).thenReturn(false);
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
        verify(loginLogFacade).recordAsync(any());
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
            verify(onlineUserFacade).recordLoginSession(eq(1L), eq("alice"), any(), eq("127.0.0.1"), eq("JUnit"));
            verify(loginLogFacade).record(any());
        }
    }

    @Test
    @DisplayName("register：用户名已存在")
    void register_usernameExists() {
        when(authConfigPort.isRegisterEnabled()).thenReturn(true);
        when(authConfigPort.getRegisterPerIpMinute()).thenReturn(0);
        when(authConfigPort.getRegisterMinPasswordLength()).thenReturn(6);
        when(authConfigPort.isRegisterCaptchaEnabled()).thenReturn(false);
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
        when(authConfigPort.isRegisterEnabled()).thenReturn(true);
        when(authConfigPort.getRegisterPerIpMinute()).thenReturn(0);
        when(authConfigPort.getRegisterMinPasswordLength()).thenReturn(6);
        when(authConfigPort.isRegisterCaptchaEnabled()).thenReturn(false);
        when(authConfigPort.isRegisterNeedAudit()).thenReturn(false);
        when(authConfigPort.getRegisterDefaultRoleCode()).thenReturn("default");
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
    }

    @Test
    @DisplayName("register：同名软删除账号重注册必须归档旧用户名并分配全新 user_id，严禁 restoreById 复用旧 ID")
    void register_reRegisterDeletedUsernameAllocatesFreshUserId() {
        when(authConfigPort.isRegisterEnabled()).thenReturn(true);
        when(authConfigPort.getRegisterPerIpMinute()).thenReturn(0);
        when(authConfigPort.getRegisterMinPasswordLength()).thenReturn(6);
        when(authConfigPort.isRegisterCaptchaEnabled()).thenReturn(false);
        when(authConfigPort.isRegisterNeedAudit()).thenReturn(false);
        when(authConfigPort.getRegisterDefaultRoleCode()).thenReturn("default");

        UserDO deletedOld = ServiceTestFixtures.user(99L, "bob", 1);
        deletedOld.setDeleted(1);
        when(userMapper.selectByUsernameRaw("bob")).thenReturn(deletedOld);
        when(userMapper.archiveDeletedUsername(eq(99L), argThat(name -> name.startsWith("bob_del_99_"))))
                .thenReturn(1);
        when(passwordEncoder.encode("secret123")).thenReturn("$sm3$enc");
        when(roleMapper.selectOne(MybatisMockMatchers.anyLambdaQueryWrapper())).thenReturn(null);
        doAnswer(inv -> {
            UserDO u = inv.getArgument(0);
            u.setId(200L);
            return 1;
        }).when(userMapper).insert(any(UserDO.class));

        RegisterReqVO req = new RegisterReqVO();
        req.setUsername("bob");
        req.setPassword("secret123");

        assertFalse(authService.register(req, "127.0.0.1"));
        verify(userMapper, never()).restoreById(anyLong());
        verify(userMapper).archiveDeletedUsername(eq(99L), anyString());
        verify(userMapper).insert(argThat((UserDO u) -> "bob".equals(u.getUsername())));
    }

    @Test
    @DisplayName("sendSmsCode：滑块校验必须前置到查库之前，未绑定手机号静默返回不泄露存在性")
    void sendSmsCode_sliderBeforeDbLookupAndSilentOnUnbound() {
        when(authConfigPort.isSmsEnabled()).thenReturn(true);
        when(authConfigPort.isSmsLoginEnabled()).thenReturn(true);
        when(authConfigPort.getSmsSendIntervalSeconds()).thenReturn(0);
        when(authConfigPort.getSmsPerIpMinute()).thenReturn(0);
        when(authConfigPort.getSmsPerPhoneDaily()).thenReturn(0);
        when(authConfigPort.getSmsPerIpDaily()).thenReturn(0);
        when(authConfigPort.isSmsLoginSliderCaptchaEnabled()).thenReturn(true);
        when(sliderCaptchaService.verifyAndConsume("u1", "bad", "sms", "127.0.0.1"))
                .thenReturn("滑块校验失败");

        com.admin.server.platform.iam.interfaces.vo.SmsCodeReqVO req = new com.admin.server.platform.iam.interfaces.vo.SmsCodeReqVO();
        req.setPhone("13900139000");
        req.setUuid("u1");
        req.setCode("bad");

        BusinessException sliderEx = assertThrows(BusinessException.class,
                () -> authService.sendSmsCode(req, "127.0.0.1"));
        assertEquals("滑块校验失败", sliderEx.getMessage());
        verify(userMapper, never()).selectOne(any());

        // 滑块通过但手机号未绑定：不得抛“未绑定”泄露账号存在性，也不得调用短信网关
        when(sliderCaptchaService.verifyAndConsume("u2", "ok", "sms", "127.0.0.1")).thenReturn(null);
        when(blindIndexService.generateCandidates("13900139000")).thenReturn(java.util.List.of("hash-1"));
        when(userMapper.selectOne(MybatisMockMatchers.anyLambdaQueryWrapper())).thenReturn(null);
        req.setUuid("u2");
        req.setCode("ok");

        assertDoesNotThrow(() -> authService.sendSmsCode(req, "127.0.0.1"));
        verify(smsFacade, never()).sendCode(anyString(), anyString());
    }

    @Test
    @DisplayName("loginBySms：未绑定手机号且验证码错误时返回统一提示，不泄露账号存在性")
    void loginBySms_phoneNotBound() {
        when(authConfigPort.isSmsLoginEnabled()).thenReturn(true);
        when(authConfigPort.isSmsEnabled()).thenReturn(true);
        when(userMapper.selectOne(MybatisMockMatchers.anyLambdaQueryWrapper())).thenReturn(null);

        LoginReqVO req = new LoginReqVO();
        req.setPhone("13800138000");
        req.setCode("123456");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.loginBySms(req, "127.0.0.1", "JUnit"));

        assertEquals(400, ex.getCode());
        assertFalse(ex.getMessage().contains("未绑定"), "不得在登录响应中暴露手机号未绑定状态");
        assertTrue(ex.getMessage().contains("验证码错误"));
    }

    @Test
    @DisplayName("loginBySms：验证码正确时登录成功")
    void loginBySms_success() {
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            SaSession session = mock(SaSession.class);
            stp.when(StpUtil::getSession).thenReturn(session);

            when(authConfigPort.isSmsLoginEnabled()).thenReturn(true);
            when(authConfigPort.isSmsEnabled()).thenReturn(true);
            when(authConfigPort.isAliyunAuthSmsProvider()).thenReturn(false);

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
        when(authConfigPort.isSmsEnabled()).thenReturn(true);
        when(authConfigPort.isSmsLoginEnabled()).thenReturn(true);
        when(authConfigPort.getSmsPerIpMinute()).thenReturn(0);
        when(authConfigPort.getSmsPerIpDaily()).thenReturn(0);
        when(authConfigPort.getSmsPerPhoneDaily()).thenReturn(0);
        when(authConfigPort.getSmsSendIntervalSeconds()).thenReturn(60);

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
        when(authConfigPort.getLoginPerIpMinute()).thenReturn(5);
        RAtomicLong counter = mock(RAtomicLong.class);
        when(counter.incrementAndGet()).thenReturn(6L);
        when(redissonClient.getAtomicLong(contains("auth:rl:login"))).thenReturn(counter);

        LoginReqVO req = loginReq("alice", "secret");
        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.loginByAccount(req, "10.0.0.1", "JUnit"));

        assertEquals(429, ex.getCode());
        assertTrue(ex.getMessage().contains("频繁"));
    }

    @Test
    @DisplayName("verifySmsCode：阿里云认证通道通过 SmsFacade 核验")
    void verifySmsCode_delegatesToSmsFacade() {
        when(authConfigPort.isSmsEnabled()).thenReturn(true);
        when(authConfigPort.isAliyunAuthSmsProvider()).thenReturn(true);
        when(smsFacade.verifyCode("13800138000", "654321")).thenReturn(true);

        SmsCodeVerifyReqVO req = new SmsCodeVerifyReqVO();
        req.setPhone("13800138000");
        req.setCode("654321");

        assertTrue(authService.verifySmsCode(req));
        verify(smsFacade).verifyCode("13800138000", "654321");
    }

    @Test
    @DisplayName("loginByAccount：已被风控封禁的账号直接拒绝登录（403）")
    void loginByAccount_rejectsRiskBlockedAccount() {
        UserDO user = ServiceTestFixtures.user(77L, "alice", 1);
        user.setPassword("$2a$10$encoded");
        when(authConfigPort.getLoginPerIpMinute()).thenReturn(0);
        when(authConfigPort.isCaptchaEnabled()).thenReturn(false);
        when(userMapper.selectOne(MybatisMockMatchers.anyLambdaQueryWrapper())).thenReturn(user);
        when(passwordEncoder.matches("secret", "$2a$10$encoded")).thenReturn(true);
        when(securityFacade.isPrincipalBlocked("user:77")).thenReturn(true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.loginByAccount(loginReq("alice", "secret"), "10.0.0.2", "JUnit"));

        assertEquals(403, ex.getCode());
        assertTrue(ex.getMessage().contains("临时限制"));
    }

    @Test
    @DisplayName("loginByAccount：图形验证码使用 getAndDelete 一次即毁，输错时记录 CAPTCHA_FAIL")
    void loginByAccount_imageCaptchaAtomicConsumeAndScoresOnFailure() {
        when(authConfigPort.getLoginPerIpMinute()).thenReturn(0);
        when(authConfigPort.isCaptchaEnabled()).thenReturn(true);
        when(authConfigPort.getCaptchaType()).thenReturn("image");

        @SuppressWarnings("unchecked")
        RBucket<String> captchaBucket = mock(RBucket.class);
        when(redissonClient.<String>getBucket("captcha:uuid-1")).thenReturn(captchaBucket);
        when(captchaBucket.getAndDelete()).thenReturn("ABCD");

        LoginReqVO req = loginReq("alice", "secret");
        req.setUuid("uuid-1");
        req.setCode("WXYZ");

        BusinessException ex = assertThrows(BusinessException.class,
                () -> authService.loginByAccount(req, "10.0.0.3", "JUnit"));

        assertEquals(400, ex.getCode());
        verify(captchaBucket).getAndDelete();
        verify(securityFacade).addRisk(eq("10.0.0.3"), eq("10.0.0.3"), eq(3),
                eq("CAPTCHA_FAIL"), eq("WARNING"), eq("/auth/login"), eq("POST"), any(), contains("图形验证码"));
    }

    private static LoginReqVO loginReq(String username, String password) {
        LoginReqVO req = new LoginReqVO();
        req.setUsername(username);
        req.setPassword(password);
        return req;
    }
}