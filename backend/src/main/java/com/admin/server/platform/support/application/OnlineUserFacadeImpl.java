package com.admin.server.platform.support.application;
import com.admin.server.platform.support.api.OnlineUserFacade;

import com.admin.server.platform.support.application.monitor.OnlineUserService;
import com.admin.server.platform.support.interfaces.vo.OnlineUserVO;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 在线用户契约实现。
 */
@Service
public class OnlineUserFacadeImpl implements OnlineUserFacade {

    private final OnlineUserService onlineUserService;

    public OnlineUserFacadeImpl(OnlineUserService onlineUserService) {
        this.onlineUserService = onlineUserService;
    }

    @Override
    public void touchLastAccess(Long userId) {
        if (userId != null && userId > 0) {
            onlineUserService.touchLastAccess(userId);
        }
    }

    @Override
    public void forceLogout(Long userId) {
        if (userId != null && userId > 0) {
            onlineUserService.forceLogout(userId);
        }
    }

    @Override
    public void recordLoginSession(Long userId, String username, String nickname, String clientIp, String userAgent) {
        onlineUserService.recordLoginSession(userId, username, nickname, clientIp, userAgent);
    }

    @Override
    public int countOnlineUsers() {
        return onlineUserService.countOnlineUsers();
    }

    @Override
    public List<OnlineUserInfo> listOnlineUsers() {
        return onlineUserService.listOnlineUsers().stream().map(this::toInfo).toList();
    }

    private OnlineUserInfo toInfo(OnlineUserVO vo) {
        return new OnlineUserInfo(
                vo.getUserId(),
                vo.getLoginName(),
                vo.getNickname(),
                vo.getAvatar(),
                vo.getDeptName(),
                vo.getIpaddr(),
                vo.getLoginLocation(),
                vo.getBrowser(),
                vo.getOs(),
                vo.getStatus(),
                vo.getLoginTime(),
                vo.getLastAccessTime(),
                vo.getTokenId());
    }
}
