package com.admin.server.platform.support.api;

import java.util.List;

/**
 * 在线用户契约（供兄弟上下文查询在线状态、触达与强退）。
 */
public interface OnlineUserFacade {

    record OnlineUserInfo(Long userId, String loginName, String nickname, String avatar, String deptName,
                          String ipaddr, String loginLocation, String browser, String os,
                          Integer status, String loginTime, String lastAccessTime, String tokenId) {
    }

    void touchLastAccess(Long userId);

    void forceLogout(Long userId);

    void recordLoginSession(Long userId, String username, String nickname, String clientIp, String userAgent);

    int countOnlineUsers();

    List<OnlineUserInfo> listOnlineUsers();
}
