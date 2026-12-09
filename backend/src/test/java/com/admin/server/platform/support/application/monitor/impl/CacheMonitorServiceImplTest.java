package com.admin.server.platform.support.application.monitor.impl;

import com.admin.server.common.exception.BusinessException;
import com.admin.server.platform.support.interfaces.vo.CacheKeysVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.connection.DataType;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.Iterator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("缓存监控敏感键安全隔离")
class CacheMonitorServiceImplTest {

    private StringRedisTemplate stringRedisTemplate;
    private RedissonClient redissonClient;
    private CacheMonitorServiceImpl service;

    @BeforeEach
    void setUp() {
        stringRedisTemplate = mock(StringRedisTemplate.class);
        redissonClient = mock(RedissonClient.class);
        service = new CacheMonitorServiceImpl(stringRedisTemplate, redissonClient);
    }

    @Test
    @DisplayName("禁止读取会话令牌、安全密钥与系统配置缓存值")
    void blocksReadingSensitiveKeys() {
        List<String> forbiddenKeys = List.of(
                "Authorization:login:token:abc",
                "satoken:login:session:1",
                "security:sm2:keypair",
                "security:session-sm4:client-12345678",
                "security:session-sign:client-12345678",
                "cache:sys:config:groups",
                "captcha:image:uuid1",
                "sms:login:code:13800138000",
                "auth:rl:login:127.0.0.1",
                "pay:notify:wx:evt-1"
        );
        for (String key : forbiddenKeys) {
            BusinessException ex = assertThrows(BusinessException.class, () -> service.getValue(key),
                    "高敏键必须拒绝读取: " + key);
            assertEquals(403, ex.getCode());
        }
        verify(stringRedisTemplate, never()).type(any());
    }

    @Test
    @DisplayName("禁止删除 security:* 与支付防重放等系统关键缓存键")
    void blocksDeletingSecurityKeys() {
        List<String> forbiddenDeleteKeys = List.of(
                "security:sm2:keypair",
                "security:nonce:abcdef1234567890",
                "security:risk:block:1.2.3.4",
                "pay:notify:alipay:123",
                "cache:sys:config:groups"
        );
        for (String key : forbiddenDeleteKeys) {
            BusinessException ex = assertThrows(BusinessException.class, () -> service.deleteKey(key),
                    "受保护键必须拒绝删除: " + key);
            assertEquals(403, ex.getCode());
        }
        verify(stringRedisTemplate, never()).delete(anyString());
    }

    @Test
    @DisplayName("扫描键列表时自动过滤全部敏感前缀，仅返回普通业务键")
    @SuppressWarnings("unchecked")
    void scanKeysFiltersSensitivePrefixes() {
        List<String> rawKeys = List.of(
                "Authorization:login:token:secret",
                "security:sm2:keypair",
                "cache:sys:config:groups",
                "biz:dashboard:summary",
                "cache:sys:dict:sys_status"
        );
        Cursor<String> cursor = mock(Cursor.class);
        Iterator<String> it = rawKeys.iterator();
        when(cursor.hasNext()).thenAnswer(inv -> it.hasNext());
        when(cursor.next()).thenAnswer(inv -> it.next());
        when(stringRedisTemplate.scan(any(ScanOptions.class))).thenReturn(cursor);
        when(stringRedisTemplate.executePipelined(any(RedisCallback.class)))
                .thenReturn(List.of(DataType.STRING, 60L, DataType.STRING, 300L));

        CacheKeysVO result = service.scanKeys("*", 50);

        assertEquals(2, result.getCount());
        List<String> returnedKeys = result.getItems().stream().map(i -> i.getKey()).toList();
        assertEquals(List.of("biz:dashboard:summary", "cache:sys:dict:sys_status"), returnedKeys);
    }

    @Test
    @DisplayName("普通业务键仍可正常读取")
    @SuppressWarnings("unchecked")
    void normalBusinessKeyRemainsReadable() {
        when(stringRedisTemplate.type("biz:demo:counter")).thenReturn(DataType.STRING);
        when(stringRedisTemplate.getExpire("biz:demo:counter")).thenReturn(120L);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(stringRedisTemplate.opsForValue()).thenReturn(ops);
        when(ops.get("biz:demo:counter")).thenReturn("42");

        var vo = service.getValue("biz:demo:counter");
        assertEquals("biz:demo:counter", vo.getKey());
        assertEquals("42", vo.getValue());
    }
}
