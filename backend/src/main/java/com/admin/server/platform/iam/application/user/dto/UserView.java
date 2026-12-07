package com.admin.server.platform.iam.application.user.dto;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * 用户读模型。
 *
 * <p>应用层对外只暴露该视图，避免 {@code UserDO} 泄露到接口层与兄弟模块。
 * 字段只包含展示与业务判断所需内容，不含密码、盲索引等敏感列。</p>
 */
@Data
public class UserView {

    private Long id;
    private String username;
    private String nickname;
    private String mobile;
    private String email;
    private String avatar;
    private Integer status;
    private Long deptId;
    private String deptName;
    private Set<Long> roleIds;
    private String postNames;
    private List<Long> postIds;
    private Boolean loginLocked;
    private Long loginLockRemainSeconds;
    private Integer loginFailCount;
    private String loginRecentIp;
    private Boolean loginIpLocked;
    private Long loginIpLockRemainSeconds;
    private Integer loginIpFailCount;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
