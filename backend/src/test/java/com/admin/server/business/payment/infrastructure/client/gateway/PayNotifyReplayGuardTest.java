package com.admin.server.business.payment.infrastructure.client.gateway;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("PayNotifyReplayGuard 回调时间戳与防重放单元测试")
class PayNotifyReplayGuardTest {

    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private PayNotifyReplayGuard guard;

    @BeforeEach
    void setUp() {
        guard = new PayNotifyReplayGuard(stringRedisTemplate, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("微信时间戳在 ±5 分钟窗口内允许通过，超出窗口或格式非法拒绝")
    void validateWechatTimestamp_windowCheck() {
        long nowSec = NOW.getEpochSecond();
        assertDoesNotThrow(() -> guard.validateWechatTimestamp(String.valueOf(nowSec)));
        assertDoesNotThrow(() -> guard.validateWechatTimestamp(String.valueOf(nowSec - 299)));
        assertDoesNotThrow(() -> guard.validateWechatTimestamp(String.valueOf(nowSec + 299)));

        assertThrows(IllegalArgumentException.class,
                () -> guard.validateWechatTimestamp(String.valueOf(nowSec - 301)));
        assertThrows(IllegalArgumentException.class,
                () -> guard.validateWechatTimestamp(String.valueOf(nowSec + 301)));
        assertThrows(IllegalArgumentException.class, () -> guard.validateWechatTimestamp("not-a-number"));
        assertThrows(IllegalArgumentException.class, () -> guard.validateWechatTimestamp(""));
    }

    @Test
    @DisplayName("支付宝 notify_time 遵循东八区时区及保留窗口校验")
    void validateAlipayTimestamp_windowCheck() {
        // 2026-12-06T10:00:00Z = 2026-12-06 18:00:00 Asia/Shanghai
        assertDoesNotThrow(() -> guard.validateAlipayTimestamp("2026-12-06 18:00:00"));
        assertDoesNotThrow(() -> guard.validateAlipayTimestamp("2026-12-06 18:04:59"));
        assertDoesNotThrow(() -> guard.validateAlipayTimestamp("2026-12-05 17:00:00"));

        // 超过未来 5 分钟
        assertThrows(IllegalArgumentException.class, () -> guard.validateAlipayTimestamp("2026-12-06 18:05:01"));
        // 超过 25 小时历史保留窗口
        assertThrows(IllegalArgumentException.class, () -> guard.validateAlipayTimestamp("2026-12-05 16:59:59"));
        assertThrows(IllegalArgumentException.class, () -> guard.validateAlipayTimestamp("2026/12/06 18:00:00"));
    }

    @Test
    @DisplayName("微信原包防重放：同 (serial, timestamp, nonce) 第二次必须被拒绝")
    void tryAcquireWechatRequest_blocksReplay() {
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), eq("1"), anyLong(), eq(TimeUnit.MINUTES)))
                .thenReturn(true, false);

        assertTrue(guard.tryAcquireWechatRequest("CERT_01", "1796551200", "nonce-abc-123"));
        assertFalse(guard.tryAcquireWechatRequest("CERT_01", "1796551200", "nonce-abc-123"));
    }

    @Test
    @DisplayName("支付宝 notify_id 并发锁抢占与释放正常")
    void alipayLock_acquireAndRelease() {
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(eq("pay:notify:alipay:lock:NOTIFY_1"), eq("1"), anyLong(), eq(TimeUnit.SECONDS)))
                .thenReturn(true, false);

        assertTrue(guard.tryAcquireAlipayLock("NOTIFY_1"));
        assertFalse(guard.tryAcquireAlipayLock("NOTIFY_1"));

        guard.releaseAlipayLock("NOTIFY_1");
        verify(stringRedisTemplate).delete("pay:notify:alipay:lock:NOTIFY_1");
    }
}
