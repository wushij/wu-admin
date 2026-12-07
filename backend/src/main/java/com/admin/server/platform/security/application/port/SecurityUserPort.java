package com.admin.server.platform.security.application.port;

import java.util.Collection;
import java.util.Map;

/**
 * 安全风控的用户信息端口。
 *
 * <p>风控事件需要展示用户名/昵称，但用户数据属于身份上下文。
 * 通过本端口隔离，安全上下文不直接依赖 {@code UserMapper}/{@code UserDO}。</p>
 */
public interface SecurityUserPort {

    record UserInfo(Long id, String username, String nickname) {
    }

    /**
     * 批量查询用户展示信息；不存在的 id 不出现在结果中。
     */
    Map<Long, UserInfo> getUsers(Collection<Long> ids);
}
