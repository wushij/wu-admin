package com.admin.server.platform.iam.application.auth.impl;

import com.admin.server.platform.iam.application.auth.vo.LoginLockStatusVO;
import com.admin.server.platform.config.api.AuthConfigPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("LoginLockServiceImpl 单元测试")
class LoginLockServiceImplTest {

    @Mock
    private RedissonClient redissonClient;
    @Mock
    private AuthConfigPort authConfigPort;

    @InjectMocks
    private LoginLockServiceImpl loginLockService;

    @SuppressWarnings("unchecked")
    private RBucket<Object> mockBucket() {
        return mock(RBucket.class);
    }

    @Test
    @DisplayName("recordLoginFailure：账号与 IP 使用不同阈值并走 Redis 原子自增防并发绕过")
    void recordLoginFailure_usesSeparateThresholds() {
        when(authConfigPort.getMaxRetryCount()).thenReturn(5);
        when(authConfigPort.getMaxRetryCountIp()).thenReturn(20);
        when(authConfigPort.getLockTimeMinutes()).thenReturn(10);

        RAtomicLong userFailCounter = mock(RAtomicLong.class);
        RBucket<Object> userLockBucket = mockBucket();
        RAtomicLong ipFailCounter = mock(RAtomicLong.class);
        RBucket<Object> ipLockBucket = mockBucket();
        when(redissonClient.getAtomicLong("auth:login:fail:user:alice")).thenReturn(userFailCounter);
        when(redissonClient.getBucket("auth:login:lock:user:alice")).thenReturn(userLockBucket);
        when(redissonClient.getAtomicLong("auth:login:fail:ip:127.0.0.1")).thenReturn(ipFailCounter);
        when(redissonClient.getBucket("auth:login:lock:ip:127.0.0.1")).thenReturn(ipLockBucket);
        when(userFailCounter.incrementAndGet()).thenReturn(5L);
        when(ipFailCounter.incrementAndGet()).thenReturn(20L);

        loginLockService.recordLoginFailure("alice", "127.0.0.1");

        verify(userFailCounter).incrementAndGet();
        verify(ipFailCounter).incrementAndGet();
        verify(userLockBucket).set(anyLong(), eq(Duration.ofMinutes(10)));
        verify(ipLockBucket).set(anyLong(), eq(Duration.ofMinutes(10)));
        verify(userFailCounter).delete();
        verify(ipFailCounter).delete();
    }

    @Test
    @DisplayName("clearLoginFailure：小号登录成功只清除该账号失败计数，严禁清空 IP 锁或 IP 失败计数")
    void clearLoginFailure_doesNotClearIpLock() {
        RAtomicLong userFailCounter = mock(RAtomicLong.class);
        RBucket<Object> userLockBucket = mockBucket();
        when(redissonClient.getAtomicLong("auth:login:fail:user:alt_account")).thenReturn(userFailCounter);
        when(redissonClient.getBucket("auth:login:lock:user:alt_account")).thenReturn(userLockBucket);

        loginLockService.clearLoginFailure("alt_account", "1.2.3.4");

        verify(userFailCounter).delete();
        verify(userLockBucket).delete();
        verify(redissonClient, never()).getAtomicLong("auth:login:fail:ip:1.2.3.4");
        verify(redissonClient, never()).getBucket("auth:login:lock:ip:1.2.3.4");
    }

    @Test
    @DisplayName("getUserLockStatus：已锁定时返回剩余秒数")
    void getUserLockStatus_locked() {
        RBucket<Object> lockBucket = mockBucket();
        when(redissonClient.getBucket("auth:login:lock:user:alice")).thenReturn(lockBucket);
        when(lockBucket.get()).thenReturn(System.currentTimeMillis());
        when(lockBucket.remainTimeToLive()).thenReturn(125_000L);

        LoginLockStatusVO status = loginLockService.getUserLockStatus("alice");

        assertTrue(status.isLocked());
        assertEquals(125L, status.getRemainSeconds());
    }

    @Test
    @DisplayName("unlockIp：清除 fail 与 lock key")
    void unlockIp_clearsKeys() {
        RAtomicLong failCounter = mock(RAtomicLong.class);
        RBucket<Object> lockBucket = mockBucket();
        when(redissonClient.getAtomicLong("auth:login:fail:ip:127.0.0.1")).thenReturn(failCounter);
        when(redissonClient.getBucket("auth:login:lock:ip:127.0.0.1")).thenReturn(lockBucket);

        loginLockService.unlockIp("127.0.0.1");

        verify(failCounter).delete();
        verify(lockBucket).delete();
    }

    @Test
    @DisplayName("unlockUser：清除 fail 与 lock key")
    void unlockUser_clearsKeys() {
        RAtomicLong failCounter = mock(RAtomicLong.class);
        RBucket<Object> lockBucket = mockBucket();
        when(redissonClient.getAtomicLong("auth:login:fail:user:alice")).thenReturn(failCounter);
        when(redissonClient.getBucket("auth:login:lock:user:alice")).thenReturn(lockBucket);

        loginLockService.unlockUser("alice");

        verify(failCounter).delete();
        verify(lockBucket).delete();
    }
}
