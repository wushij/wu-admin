package com.admin.server.platform.iam.application.auth;

import com.admin.server.platform.config.api.AuthConfigPort;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserMapper;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.admin.server.platform.security.api.SecurityFacade;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RSet;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("AuthForgotPasswordService 防用户名批量枚举测试")
class AuthForgotPasswordServiceTest {

    @Test
    @DisplayName("同一 IP 5 分钟内查询超过 5 个不同用户名时拒绝并联动风控记分")
    @SuppressWarnings("unchecked")
    void blocksAndScoresWhenProbingDistinctUsernames() {
        UserMapper userMapper = mock(UserMapper.class);
        AuthConfigPort authConfigPort = mock(AuthConfigPort.class);
        ProfileSmsPasswordService smsPasswordService = mock(ProfileSmsPasswordService.class);
        RedissonClient redissonClient = mock(RedissonClient.class);
        SecurityFacade securityFacade = mock(SecurityFacade.class);
        ObjectProvider<SecurityFacade> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(securityFacade);

        AuthForgotPasswordService service = new AuthForgotPasswordService(
                userMapper, authConfigPort, smsPasswordService, redissonClient, provider);

        RSet<String> probeSet = mock(RSet.class);
        when(redissonClient.<String>getSet("auth:rl:forgot-probe:8.8.4.4")).thenReturn(probeSet);
        // 前 4 个放行，第 5 个达到上限触发拦截
        when(probeSet.size()).thenReturn(1, 2, 5, 5);

        assertNull(service.checkAntiEnumProbe("8.8.4.4", "user1"));
        assertNotNull(service.checkAntiEnumProbe("8.8.4.4", "user2"));
        verify(securityFacade).addRisk(eq("ip:8.8.4.4"), eq("8.8.4.4"), eq(20),
                eq("CODE_BRUTE_FORCE"), eq("BLOCKED"), eq("/auth/forgot-password/check"),
                eq("POST"), anyString(), contains("枚举"));
    }

    @Test
    @DisplayName("validateUserForForgot：明确区分账号不存在、账号停用与未绑定手机号")
    void validateUserForForgotReturnsClearMessages() {
        UserMapper userMapper = mock(UserMapper.class);
        AuthConfigPort authConfigPort = mock(AuthConfigPort.class);
        ProfileSmsPasswordService smsPasswordService = mock(ProfileSmsPasswordService.class);
        RedissonClient redissonClient = mock(RedissonClient.class);
        when(authConfigPort.isSmsEnabled()).thenReturn(true);

        AuthForgotPasswordService service = new AuthForgotPasswordService(
                userMapper, authConfigPort, smsPasswordService, redissonClient, null);

        assertEquals("该账号不存在，请检查用户名", service.validateUserForForgot(null));

        UserDO deleted = new UserDO();
        deleted.setUsername("ghost");
        deleted.setDeleted(1);
        assertEquals("该账号不存在，请检查用户名", service.validateUserForForgot(deleted));

        UserDO disabled = new UserDO();
        disabled.setUsername("bob");
        disabled.setStatus(0);
        disabled.setMobile("13800138000");
        assertEquals("账号已停用，请联系管理员", service.validateUserForForgot(disabled));

        UserDO noMobile = new UserDO();
        noMobile.setUsername("alice");
        noMobile.setStatus(1);
        assertEquals("该账号未绑定手机号，请联系管理员重置密码", service.validateUserForForgot(noMobile));

        UserDO valid = new UserDO();
        valid.setUsername("alice");
        valid.setStatus(1);
        valid.setMobile("13800138000");
        assertNull(service.validateUserForForgot(valid));
    }
}
