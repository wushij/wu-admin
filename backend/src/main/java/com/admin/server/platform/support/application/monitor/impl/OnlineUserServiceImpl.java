package com.admin.server.platform.support.application.monitor.impl;
import lombok.RequiredArgsConstructor;

import com.admin.server.common.util.UserAgentUtils;
import cn.hutool.json.JSONUtil;
import cn.dev33.satoken.stp.StpUtil;
import com.admin.server.framework.config.DynamicConfigProvider;
import com.admin.server.framework.security.core.service.SessionKeyManager;
import com.admin.server.framework.security.core.service.TokenService;
import com.admin.server.framework.websocket.MessageWebSocketHandler;
import com.admin.server.common.util.ClientIpUtils;
import com.admin.server.common.util.IpLocationUtils;
import com.admin.server.common.exception.BusinessException;
import com.admin.server.platform.support.interfaces.vo.OnlineUserVO;
import com.admin.server.platform.iam.api.DataScopeFacade;
import com.admin.server.platform.iam.api.IdentityFacade;
import com.admin.server.platform.iam.api.OrgQueryFacade;
import com.admin.server.platform.support.application.monitor.OnlineUserService;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBucket;
import org.redisson.api.RKeys;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class OnlineUserServiceImpl implements OnlineUserService {

    private static final String ONLINE_DETAIL_PREFIX = "monitor:online:detail:";
    private static final String ONLINE_ACTIVE_PREFIX = "dashboard:online:user:";
    /** 同一用户两次 touch 间隔，减轻每个 API 请求写 Redis 的压力 */
    private static final long TOUCH_THROTTLE_MS = 45_000L;

    /** 进程内节流（单机部署）；登录/强退时同步维护 */
    private final ConcurrentHashMap<Long, Long> touchThrottleCache = new ConcurrentHashMap<>();

    private final RedissonClient redissonClient;
    private final TokenService tokenService;
    private final IdentityFacade identityFacade;
    private final OrgQueryFacade orgQueryFacade;
    private final DataScopeFacade dataScopeFacade;
    private final DynamicConfigProvider dynamicConfigProvider;
    private final SessionKeyManager sessionKeyManager;
    private final MessageWebSocketHandler messageWebSocketHandler;

    @Autowired
    public OnlineUserServiceImpl(RedissonClient redissonClient,
                                 TokenService tokenService,
                                 IdentityFacade identityFacade,
                                 OrgQueryFacade orgQueryFacade,
                                 DataScopeFacade dataScopeFacade,
                                 DynamicConfigProvider dynamicConfigProvider,
                                 ObjectProvider<SessionKeyManager> sessionKeyManagerProvider,
                                 ObjectProvider<MessageWebSocketHandler> webSocketHandlerProvider) {
        this.redissonClient = redissonClient;
        this.tokenService = tokenService;
        this.identityFacade = identityFacade;
        this.orgQueryFacade = orgQueryFacade;
        this.dataScopeFacade = dataScopeFacade;
        this.dynamicConfigProvider = dynamicConfigProvider;
        this.sessionKeyManager = sessionKeyManagerProvider != null ? sessionKeyManagerProvider.getIfAvailable() : null;
        this.messageWebSocketHandler = webSocketHandlerProvider != null ? webSocketHandlerProvider.getIfAvailable() : null;
    }

    /** 兼容既有 6 参单测构造器 */
    public OnlineUserServiceImpl(RedissonClient redissonClient,
                                 TokenService tokenService,
                                 IdentityFacade identityFacade,
                                 OrgQueryFacade orgQueryFacade,
                                 DataScopeFacade dataScopeFacade,
                                 DynamicConfigProvider dynamicConfigProvider) {
        this(redissonClient, tokenService, identityFacade, orgQueryFacade, dataScopeFacade,
                dynamicConfigProvider, null, null);
    }

    @Data
    public static class OnlineDetail {
        private Long userId;
        private String username;
        private String nickname;
        private String deptName;
        private String ipaddr;
        private String loginLocation;
        private String browser;
        private String os;
        private Long loginTime;
        private Long lastAccessTime;
    }

    @Override
    public void recordLoginSession(Long userId, String username, String nickname, HttpServletRequest request) {
        recordLoginSession(userId, username, nickname, ClientIpUtils.resolve(request), request.getHeader("User-Agent"));
    }

    @Override
    public void recordLoginSession(Long userId, String username, String nickname, String clientIp, String userAgent) {
        OnlineDetail detail = new OnlineDetail();
        detail.setUserId(userId);
        detail.setUsername(username);
        detail.setNickname(nickname);
        detail.setIpaddr(clientIp);
        detail.setLoginLocation(resolveLocation(clientIp));
        detail.setBrowser(UserAgentUtils.parseBrowser(userAgent));
        detail.setOs(UserAgentUtils.parseOsFromUserAgent(userAgent));
        long now = System.currentTimeMillis();
        detail.setLoginTime(now);
        detail.setLastAccessTime(now);

        IdentityFacade.UserInfo user = identityFacade.getUserForDisplay(userId);
        if (user != null && user.deptId() != null) {
            OrgQueryFacade.DeptInfo dept = orgQueryFacade.getDept(user.deptId());
            if (dept != null) {
                detail.setDeptName(dept.name());
            }
        }

        RBucket<String> bucket = redissonClient.getBucket(ONLINE_DETAIL_PREFIX + userId);
        setWithTtl(bucket, JSONUtil.toJsonStr(detail), 1, TimeUnit.DAYS);

        refreshActiveMarker(userId, now);
        touchThrottleCache.put(userId, now);
    }

    @Override
    public void touchLastAccess(Long userId) {
        if (userId == null) {
            return;
        }
        long now = System.currentTimeMillis();
        Long lastTouch = touchThrottleCache.get(userId);
        if (lastTouch != null && now - lastTouch < TOUCH_THROTTLE_MS) {
            return;
        }
        touchThrottleCache.put(userId, now);
        refreshActiveMarker(userId, now);

        RBucket<String> bucket = redissonClient.getBucket(ONLINE_DETAIL_PREFIX + userId);
        String json = bucket.get();
        if (json != null) {
            OnlineDetail detail = JSONUtil.toBean(json, OnlineDetail.class);
            detail.setLastAccessTime(now);
            setWithTtl(bucket, JSONUtil.toJsonStr(detail), 1, TimeUnit.DAYS);
        }
    }

    @Override
    public int countOnlineUsers() {
        Set<Long> userIds = new LinkedHashSet<>(resolveActiveUserIds());
        if (userIds.isEmpty()) {
            return 0;
        }
        try {
            if (dataScopeFacade.currentScope().all()) {
                return userIds.size();
            }
            int count = 0;
            for (Long userId : userIds) {
                if (dataScopeFacade.isUserVisible(userId)) {
                    count++;
                }
            }
            return count;
        } catch (Exception e) {
            return userIds.size();
        }
    }

    @Override
    public List<OnlineUserVO> listOnlineUsers() {
        List<OnlineUserVO> list = new ArrayList<>();
        boolean isAll = false;
        try {
            isAll = dataScopeFacade.currentScope().all();
        } catch (Exception ignored) {}

        for (Long userId : resolveActiveUserIds()) {
            try {
                if (!isUserActive(userId)) {
                    continue;
                }
                // 组织数据权限隔离：非超管只能查看当前组织数据范围内的在线用户
                if (!isAll && !dataScopeFacade.isUserVisible(userId)) {
                    continue;
                }
                TokenService.LoginInfo loginInfo = tokenService.getLoginInfo(userId);
                if (loginInfo == null) {
                    continue;
                }
                if (redissonClient.getBucket(ONLINE_ACTIVE_PREFIX + userId).get() == null) {
                    touchLastAccess(userId);
                }
                list.add(buildVo(userId, loginInfo));
            } catch (Exception e) {
                log.warn("加载在线用户信息失败 userId={}", userId, e);
            }
        }
        list.sort((a, b) -> Long.compare(
                parseTime(b.getLastAccessTime()),
                parseTime(a.getLastAccessTime())));
        return list;
    }

    private boolean isUserActive(Long userId) {
        if (userId == null) {
            return false;
        }
        try {
            return StpUtil.isLogin(userId);
        } catch (Exception e) {
            return tokenService.getLoginInfo(userId) != null;
        }
    }

    private List<Long> resolveActiveUserIds() {
        Set<Long> ids = new LinkedHashSet<>(tokenService.listActiveUserIds());
        if (ids.isEmpty()) {
            collectUserIdsFromRedisSessions(ids);
        }
        List<Long> result = new ArrayList<>();
        for (Long userId : ids) {
            if (isUserActive(userId)) {
                result.add(userId);
            }
        }
        return result;
    }

    /** 从 Sa-Token 在 Redis 中的 session 键解析在线用户（searchSessionId 为空时的兜底） */
    @SuppressWarnings("deprecation")
    private void collectUserIdsFromRedisSessions(Set<Long> ids) {
        try {
            RKeys keys = redissonClient.getKeys();
            for (String pattern : new String[] {
                    "Authorization:login:session:*",
                    "Authorization:login:token:*"
            }) {
                Iterable<String> found = keys.getKeysByPattern(pattern, 500);
                for (String key : found) {
                    Long userId = parseLoginIdFromSaTokenKey(key);
                    if (userId != null && isUserActive(userId)) {
                        ids.add(userId);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("从 Redis 会话键解析在线用户失败", e);
        }
    }

    private Long parseLoginIdFromSaTokenKey(String key) {
        if (!StringUtils.hasText(key)) {
            return null;
        }
        int idx = key.lastIndexOf(':');
        if (idx < 0 || idx >= key.length() - 1) {
            return null;
        }
        try {
            String tokenOrId = key.substring(idx + 1).trim();
            if (tokenOrId.matches("^\\d+$")) {
                return Long.parseLong(tokenOrId);
            }
            Object loginId = StpUtil.getLoginIdByToken(tokenOrId);
            if (loginId != null) {
                return Long.parseLong(loginId.toString());
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public void forceLogout(Long userId) {
        if (userId == null) {
            return;
        }
        if (!dataScopeFacade.currentScope().all() && !dataScopeFacade.isUserVisible(userId)) {
            throw new BusinessException(403, "无权操作该用户会话");
        }
        try {
            StpUtil.kickout(userId);
        } catch (Exception ignored) {}
        try {
            StpUtil.logout(userId);
        } catch (Exception ignored) {}
        tokenService.removeToken(userId);
        if (sessionKeyManager != null) {
            sessionKeyManager.revokeAllByUser(userId);
        }
        if (messageWebSocketHandler != null) {
            messageWebSocketHandler.closeUserSessions(userId, "您已被管理员强制下线");
        }
        redissonClient.getBucket(ONLINE_DETAIL_PREFIX + userId).delete();
        redissonClient.getBucket(ONLINE_ACTIVE_PREFIX + userId).delete();
        touchThrottleCache.remove(userId);
    }

    private OnlineUserVO buildVo(Long userId, TokenService.LoginInfo loginInfo) {
        OnlineUserVO vo = new OnlineUserVO();
        vo.setUserId(userId);
        vo.setTokenId(String.valueOf(userId));

        OnlineDetail detail = loadDetail(userId);
        IdentityFacade.UserInfo user = identityFacade.getUserForDisplay(userId);

        String loginName = detail != null && StringUtils.hasText(detail.getUsername())
                ? detail.getUsername()
                : (user != null ? user.username() : loginInfo.getUsername());
        vo.setLoginName(loginName);

        String nickname = detail != null && StringUtils.hasText(detail.getNickname())
                ? detail.getNickname()
                : (user != null ? user.nickname() : "");
        vo.setNickname(nickname);
        if (user != null && StringUtils.hasText(user.avatar())) {
            vo.setAvatar(user.avatar());
        }
        String deptName = detail != null && StringUtils.hasText(detail.getDeptName()) ? detail.getDeptName() : "";
        vo.setDeptName(StringUtils.hasText(deptName) ? deptName : nickname);

        if (detail != null) {
            vo.setIpaddr(detail.getIpaddr());
            vo.setLoginLocation(detail.getLoginLocation());
            vo.setBrowser(detail.getBrowser());
            vo.setOs(detail.getOs());
            vo.setLoginTime(formatTime(detail.getLoginTime() != null ? detail.getLoginTime() : loginInfo.getCreateTime()));
            vo.setLastAccessTime(formatTime(detail.getLastAccessTime() != null ? detail.getLastAccessTime() : detail.getLoginTime()));
        } else {
            vo.setIpaddr("");
            vo.setLoginLocation("");
            vo.setBrowser("");
            vo.setOs("");
            vo.setLoginTime(formatTime(loginInfo.getCreateTime()));
            vo.setLastAccessTime(formatTime(loginInfo.getCreateTime()));
        }
        vo.setStatus(1);
        return vo;
    }

    private OnlineDetail loadDetail(Long userId) {
        RBucket<String> detailBucket = redissonClient.getBucket(ONLINE_DETAIL_PREFIX + userId);
        String json = detailBucket.get();
        if (json == null) {
            return null;
        }
        try {
            return JSONUtil.toBean(json, OnlineDetail.class);
        } catch (Exception e) {
            return null;
        }
    }

    private String resolveLocation(String ip) {
        return IpLocationUtils.resolve(ip);
    }

    private String formatTime(Long millis) {
        if (millis == null) {
            return "";
        }
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }

    private void refreshActiveMarker(Long userId, long timestamp) {
        long minutes = Math.max(10L, dynamicConfigProvider.getTokenExpirationMs() / 60_000L);
        setWithTtl(redissonClient.getBucket(ONLINE_ACTIVE_PREFIX + userId), timestamp, minutes, TimeUnit.MINUTES);
    }

    private long parseTime(String time) {
        if (!StringUtils.hasText(time)) {
            return 0L;
        }
        try {
            return LocalDateTime.parse(time, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (Exception e) {
            return 0L;
        }
    }

    @SuppressWarnings("deprecation")
    private <V> void setWithTtl(RBucket<V> bucket, V value, long duration, TimeUnit unit) {
        bucket.set(value, duration, unit);
    }
}
