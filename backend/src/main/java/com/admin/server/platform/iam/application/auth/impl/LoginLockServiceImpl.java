package com.admin.server.platform.iam.application.auth.impl;
import lombok.RequiredArgsConstructor;

import com.admin.server.platform.iam.application.auth.LoginLockService;
import com.admin.server.platform.iam.application.auth.vo.LoginLockStatusVO;
import com.admin.server.platform.config.api.AuthConfigPort;
import com.admin.server.platform.security.api.SecurityFacade;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RKeys;
import org.redisson.api.RedissonClient;
import org.redisson.api.options.KeysScanOptions;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class LoginLockServiceImpl implements LoginLockService {

    private static final String LOGIN_FAIL_USER_KEY = "auth:login:fail:user:";
    private static final String LOGIN_FAIL_IP_KEY = "auth:login:fail:ip:";
    private static final String LOGIN_LOCK_USER_KEY = "auth:login:lock:user:";
    private static final String LOGIN_LOCK_IP_KEY = "auth:login:lock:ip:";

    private final RedissonClient redissonClient;
    private final AuthConfigPort authConfigPort;
    private final SecurityFacade securityFacade;

    @Override
    public String checkLoginLockMessage(String username, String ip) {
        String userLockMsg = getLockMessage(LOGIN_LOCK_USER_KEY + username, "账号");
        if (userLockMsg != null) {
            return userLockMsg;
        }
        return getLockMessage(LOGIN_LOCK_IP_KEY + ip, "IP");
    }

    @Override
    public void recordLoginFailure(String username, String ip) {
        long lockMinutes = authConfigPort.getLockTimeMinutes();
        increaseFailAndLock(
                LOGIN_FAIL_USER_KEY + username,
                LOGIN_LOCK_USER_KEY + username,
                authConfigPort.getMaxRetryCount(),
                lockMinutes);
        increaseFailAndLock(
                LOGIN_FAIL_IP_KEY + ip,
                LOGIN_LOCK_IP_KEY + ip,
                authConfigPort.getMaxRetryCountIp(),
                lockMinutes);
        recordRisk(username, ip);
    }

    /**
     * 登录失败计入行为风险分。
     *
     * <p>账号锁定仍然是第一道闸门（默认 5 次即锁），风险分是第二层：
     * 攻击者换账号、换密码字典继续撞时，同一 IP 的分数会持续累积，
     * 由风控统一封禁，而不是只锁某一个用户名。</p>
     */
    private void recordRisk(String username, String ip) {
        try {
            securityFacade.addRisk(ip, ip, 10, "LOGIN_FAIL", "WARNING",
                    "/auth/login", "POST", "", "登录失败: username=" + username);
        } catch (Exception e) {
            log.debug("登录失败风险分记录跳过: ip={}, error={}", ip, e.getMessage());
        }
    }

    @Override
    public void clearLoginFailure(String username, String ip) {
        // 仅清除当前账号维度的失败计数与锁，禁止清除 IP 维度失败/锁定记录：
        // 否则攻击者注册小号登录成功一次即可清零 IP 计数，彻底绕过 IP 登录锁防线。
        if (StringUtils.hasText(username)) {
            String key = username.trim();
            redissonClient.getAtomicLong(LOGIN_FAIL_USER_KEY + key).delete();
            redissonClient.getBucket(LOGIN_LOCK_USER_KEY + key).delete();
        }
    }

    @Override
    public LoginLockStatusVO getUserLockStatus(String username) {
        if (!StringUtils.hasText(username)) {
            return LoginLockStatusVO.unlocked(0);
        }
        String key = username.trim();
        RBucket<Long> lockBucket = redissonClient.getBucket(LOGIN_LOCK_USER_KEY + key);
        Long lockAt = lockBucket.get();
        if (lockAt != null) {
            long ttlMs = lockBucket.remainTimeToLive();
            if (ttlMs > 0) {
                return LoginLockStatusVO.locked((ttlMs + 999) / 1000);
            }
        }
        return LoginLockStatusVO.unlocked(readFailCount(LOGIN_FAIL_USER_KEY + key));
    }

    @Override
    public Map<String, LoginLockStatusVO> getUserLockStatusMap(Collection<String> usernames) {
        Map<String, LoginLockStatusVO> map = new HashMap<>();
        if (usernames == null || usernames.isEmpty()) {
            return map;
        }
        for (String username : usernames) {
            if (StringUtils.hasText(username)) {
                map.put(username.trim(), getUserLockStatus(username));
            }
        }
        return map;
    }

    @Override
    public LoginLockStatusVO getIpLockStatus(String ip) {
        if (!StringUtils.hasText(ip)) {
            return LoginLockStatusVO.unlocked(0);
        }
        String key = ip.trim();
        RBucket<Long> lockBucket = redissonClient.getBucket(LOGIN_LOCK_IP_KEY + key);
        Long lockAt = lockBucket.get();
        if (lockAt != null) {
            long ttlMs = lockBucket.remainTimeToLive();
            if (ttlMs > 0) {
                return LoginLockStatusVO.locked((ttlMs + 999) / 1000);
            }
        }
        return LoginLockStatusVO.unlocked(readFailCount(LOGIN_FAIL_IP_KEY + key));
    }

    @Override
    public Map<String, LoginLockStatusVO> getIpLockStatusMap(Collection<String> ips) {
        Map<String, LoginLockStatusVO> map = new HashMap<>();
        if (ips == null || ips.isEmpty()) {
            return map;
        }
        for (String ip : ips) {
            if (StringUtils.hasText(ip)) {
                map.put(ip.trim(), getIpLockStatus(ip));
            }
        }
        return map;
    }

    @Override
    public void unlockUser(String username) {
        if (!StringUtils.hasText(username)) {
            return;
        }
        String key = username.trim();
        redissonClient.getAtomicLong(LOGIN_FAIL_USER_KEY + key).delete();
        redissonClient.getBucket(LOGIN_LOCK_USER_KEY + key).delete();
    }

    @Override
    public void unlockIp(String ip) {
        if (!StringUtils.hasText(ip)) {
            return;
        }
        String key = ip.trim();
        redissonClient.getAtomicLong(LOGIN_FAIL_IP_KEY + key).delete();
        redissonClient.getBucket(LOGIN_LOCK_IP_KEY + key).delete();
    }

    @Override
    public Set<String> listLockedUsernames() {
        return scanActiveLockSuffixes(LOGIN_LOCK_USER_KEY);
    }

    @Override
    public Set<String> listLockedIps() {
        return scanActiveLockSuffixes(LOGIN_LOCK_IP_KEY);
    }

    private Set<String> scanActiveLockSuffixes(String prefix) {
        Set<String> result = new HashSet<>();
        RKeys keys = redissonClient.getKeys();
        Iterable<String> keyNames = keys.getKeys(KeysScanOptions.defaults().pattern(prefix + "*"));
        for (String key : keyNames) {
            if (!StringUtils.hasText(key) || key.length() <= prefix.length()) {
                continue;
            }
            RBucket<Long> bucket = redissonClient.getBucket(key);
            Long lockAt = bucket.get();
            if (lockAt != null && bucket.remainTimeToLive() > 0) {
                result.add(key.substring(prefix.length()));
            }
        }
        return result;
    }

    private String getLockMessage(String lockKey, String lockType) {
        RBucket<Long> lockBucket = redissonClient.getBucket(lockKey);
        Long lockAt = lockBucket.get();
        if (lockAt == null) {
            return null;
        }
        long ttlSeconds = lockBucket.remainTimeToLive() / 1000;
        if (ttlSeconds <= 0) {
            return null;
        }
        long minutes = Math.max(1, (ttlSeconds + 59) / 60);
        return lockType + "已被临时锁定，请" + minutes + "分钟后再试";
    }

    private int readFailCount(String failKey) {
        try {
            return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, redissonClient.getAtomicLong(failKey).get()));
        } catch (Exception e) {
            return 0;
        }
    }

    private void increaseFailAndLock(String failKey, String lockKey, int maxRetry, long lockMinutes) {
        // 使用 Redis 原子自增，避免并发撞库时读到相同旧计数绕过锁定阈值
        RAtomicLong counter = redissonClient.getAtomicLong(failKey);
        long nextCount = counter.incrementAndGet();
        if (nextCount == 1L) {
            counter.expire(Duration.ofMinutes(lockMinutes));
        }
        if (nextCount >= maxRetry) {
            setWithTtl(redissonClient.getBucket(lockKey), System.currentTimeMillis(), lockMinutes, TimeUnit.MINUTES);
            counter.delete();
        }
    }

    private <V> void setWithTtl(RBucket<V> bucket, V value, long duration, TimeUnit unit) {
        bucket.set(value, Duration.of(duration, unit.toChronoUnit()));
    }
}
