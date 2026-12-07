package com.admin.server.platform.iam.application.user.impl;

import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.common.exception.BusinessException;
import com.admin.server.framework.security.core.crypto.BlindIndexService;
import com.admin.server.framework.security.core.service.SecurityUtils;
import com.admin.server.platform.config.api.LoginLogFacade;
import com.admin.server.platform.iam.application.ErrorCodeConstants;
import com.admin.server.platform.iam.application.auth.LoginLockService;
import com.admin.server.platform.iam.application.auth.vo.LoginLockStatusVO;
import com.admin.server.platform.iam.application.dept.DeptService;
import com.admin.server.platform.iam.application.permission.DataScopeService;
import com.admin.server.platform.iam.application.permission.PermissionService;
import com.admin.server.platform.iam.application.user.UserQueryService;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.DeptMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.PostMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserPostMapper;
import com.admin.server.platform.iam.infrastructure.persistence.po.DeptDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.PostDO;
import com.admin.server.platform.iam.application.user.dto.UserView;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserPostDO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 用户读服务实现：查询与展示字段组装。
 */
@Service
public class UserQueryServiceImpl implements UserQueryService {

    /** /list 接口最大返回条数（供下拉选择，非管理列表） */
    private static final int LIST_ALL_MAX = 2000;

    private final UserMapper userMapper;
    private final DeptMapper deptMapper;
    private final UserPostMapper userPostMapper;
    private final PostMapper postMapper;
    private final PermissionService permissionService;
    private final DataScopeService dataScopeService;
    private final DeptService deptService;
    private final LoginLockService loginLockService;
    private final LoginLogFacade loginLogFacade;
    private final BlindIndexService blindIndexService;

    public UserQueryServiceImpl(UserMapper userMapper,
                                DeptMapper deptMapper,
                                UserPostMapper userPostMapper,
                                PostMapper postMapper,
                                PermissionService permissionService,
                                DataScopeService dataScopeService,
                                DeptService deptService,
                                LoginLockService loginLockService,
                                LoginLogFacade loginLogFacade,
                                BlindIndexService blindIndexService) {
        this.userMapper = userMapper;
        this.deptMapper = deptMapper;
        this.userPostMapper = userPostMapper;
        this.postMapper = postMapper;
        this.permissionService = permissionService;
        this.dataScopeService = dataScopeService;
        this.deptService = deptService;
        this.loginLockService = loginLockService;
        this.loginLogFacade = loginLogFacade;
        this.blindIndexService = blindIndexService;
    }

    @Override
    public List<UserView> listAll() {
        LambdaQueryWrapper<UserDO> wrapper = new LambdaQueryWrapper<>();
        dataScopeService.applyUserScope(wrapper);
        wrapper.orderByAsc(UserDO::getId).last("LIMIT " + LIST_ALL_MAX);
        return toViews(userMapper.selectList(wrapper));
    }

    @Override
    public List<UserView> getEnabledUserList() {
        return toViews(userMapper.selectList(new LambdaQueryWrapper<UserDO>().eq(UserDO::getStatus, 1)));
    }

    @Override
    public List<UserView> getUserList(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        return toViews(userMapper.selectByIds(ids));
    }

    @Override
    public List<UserView> getUserListByDeptIds(Collection<Long> deptIds) {
        if (deptIds == null || deptIds.isEmpty()) {
            return Collections.emptyList();
        }
        return toViews(userMapper.selectList(new LambdaQueryWrapper<UserDO>()
                .in(UserDO::getDeptId, deptIds)));
    }

    @Override
    public PageResult<UserView> page(PageParam pageParam, String keyword, String username, String mobile,
                                    Integer status, Long deptId, Long postId, Boolean loginLocked) {
        LambdaQueryWrapper<UserDO> wrapper = new LambdaQueryWrapper<>();
        // 组织隔离：仅能查看当前角色数据范围内的用户
        dataScopeService.applyUserScope(wrapper);
        if (keyword != null && !keyword.isEmpty()) {
            // 手机号在库中是 SM4-GCM 随机化密文，每次加密 IV 不同，无法用 LIKE 做模糊匹配。
            // 因此用户名/昵称保留模糊匹配，手机号改为盲索引精确匹配（HMAC-SM3 确定性哈希）。
            // 业务含义变化：手机号从「包含匹配」收敛为「完整号码精确匹配」，
            // 这是字段级加密后维持可检索能力的必要取舍。
            List<String> mobileHashCandidates = blindIndexService.generateCandidates(keyword);
            wrapper.and(w -> {
                w.like(UserDO::getUsername, keyword)
                        .or().like(UserDO::getNickname, keyword);
                if (!mobileHashCandidates.isEmpty()) {
                    w.or().in(UserDO::getMobileHash, mobileHashCandidates);
                }
            });
        } else {
            if (username != null && !username.isEmpty()) {
                wrapper.like(UserDO::getUsername, username);
            }
            if (mobile != null && !mobile.isEmpty()) {
                // 同上：改走盲索引精确匹配，兼容密钥轮换期的历史哈希
                List<String> mobileHashCandidates = blindIndexService.generateCandidates(mobile);
                if (mobileHashCandidates.isEmpty()) {
                    // 无法生成盲索引（如入参为空/纯符号）时直接返回空结果，避免全表返回
                    return PageResult.of(Collections.emptyList(), 0L);
                }
                wrapper.in(UserDO::getMobileHash, mobileHashCandidates);
            }
        }
        if (Boolean.TRUE.equals(loginLocked)) {
            Set<String> lockedUsernames = collectLockedUsernames();
            if (lockedUsernames.isEmpty()) {
                return PageResult.of(Collections.emptyList(), 0L);
            }
            wrapper.in(UserDO::getUsername, lockedUsernames);
        }
        if (status != null) {
            wrapper.eq(UserDO::getStatus, status);
        } else {
            wrapper.in(UserDO::getStatus, 0, 1);
        }
        if (deptId != null) {
            List<Long> deptIds = deptService.listSelfAndDescendantIds(deptId);
            if (deptIds.isEmpty()) {
                wrapper.eq(UserDO::getDeptId, -1L);
            } else {
                wrapper.in(UserDO::getDeptId, deptIds);
            }
        }
        if (postId != null) {
            List<Long> userIds = userPostMapper.selectUserIdsByPostId(postId);
            if (userIds.isEmpty()) {
                wrapper.eq(UserDO::getId, -1L);
            } else {
                wrapper.in(UserDO::getId, userIds);
            }
        }
        Page<UserDO> page = userMapper.selectPage(new Page<>(pageParam.getPageNo(), pageParam.getPageSize()), wrapper);
        List<UserDO> users = page.getRecords();
        fillUserDisplayFields(users);
        fillLoginLockFields(users);
        return PageResult.of(toViews(users), page.getTotal());
    }

    @Override
    public UserView getUserForDisplay(Long id) {
        // 纯展示读取：不套组织数据权限。调用方只取昵称/头像等公开字段，
        // 否则普通用户查看他人（如公告发布人）时会被数据范围拦截成 403。
        return id == null ? null : toView(userMapper.selectById(id));
    }

    @Override
    public UserView getDetail(Long id) {
        LambdaQueryWrapper<UserDO> wrapper = new LambdaQueryWrapper<UserDO>().eq(UserDO::getId, id);
        dataScopeService.applyUserScope(wrapper);
        UserDO user = userMapper.selectOne(wrapper);
        if (user == null) {
            throw new BusinessException(403, "无权查看该用户");
        }
        fillUserDisplayFields(Collections.singletonList(user));
        fillLoginLockFields(Collections.singletonList(user));
        return toView(user);
    }

    @Override
    public PageResult<UserView> recyclePage(PageParam pageParam, String username,
                                            String mobile, Integer status, Long deptId) {
        Page<UserDO> page = new Page<>(pageParam.getPageNo(), pageParam.getPageSize());
        DataScopeService.DataScopeContext scope = dataScopeService.getCurrentScope();
        List<Long> visibleDeptIds = scope.all() ? null : scope.deptIds();
        String selfUsername = scope.selfOnly() ? SecurityUtils.getLoginUsername() : null;
        // 手机号在库中是随机化密文，回收站查询同样改走盲索引精确匹配
        List<String> mobileHashes = null;
        if (StringUtils.hasText(mobile)) {
            mobileHashes = blindIndexService.generateCandidates(mobile);
            if (mobileHashes.isEmpty()) {
                return PageResult.of(Collections.emptyList(), 0L);
            }
        }
        Page<UserDO> deletedPage = (Page<UserDO>) userMapper.selectDeletedPage(
                page, username, mobileHashes, status, deptId, visibleDeptIds, selfUsername);
        List<UserDO> users = deletedPage.getRecords();
        if (!users.isEmpty()) {
            Set<Long> deptIds = users.stream().map(UserDO::getDeptId).filter(id -> id != null).collect(Collectors.toSet());
            if (!deptIds.isEmpty()) {
                List<DeptDO> depts = deptMapper.selectByIds(deptIds);
                if (depts != null) {
                    Map<Long, String> deptNameMap = depts.stream().collect(Collectors.toMap(DeptDO::getId, DeptDO::getName));
                    users.forEach(user -> {
                        if (user.getDeptId() != null) {
                            user.setDeptName(deptNameMap.get(user.getDeptId()));
                        }
                    });
                }
            }
            users.forEach(user -> user.setRoleIds(permissionService.getUserRoleIdListByUserId(user.getId())));
        }
        return PageResult.of(toViews(users), deletedPage.getTotal());
    }

    @Override
    public Set<Long> getRoleIds(Long userId) {
        requireVisibleUser(userId);
        return permissionService.getUserRoleIdListByUserId(userId);
    }

    @Override
    public List<UserView> searchUsersByKeyword(String keyword) {
        if (!StringUtils.hasText(keyword)) {
            return Collections.emptyList();
        }
        String search = keyword.trim();
        return toViews(userMapper.selectList(new LambdaQueryWrapper<UserDO>()
                .eq(UserDO::getDeleted, 0)
                .and(q -> q.like(UserDO::getUsername, search).or().like(UserDO::getNickname, search))));
    }

    @Override
    public List<UserView> listUsersByUsernamesOrNicknames(Collection<String> names) {
        if (names == null || names.isEmpty()) {
            return Collections.emptyList();
        }
        return toViews(userMapper.selectList(new LambdaQueryWrapper<UserDO>()
                .eq(UserDO::getDeleted, 0)
                .and(q -> q.in(UserDO::getUsername, names).or().in(UserDO::getNickname, names))));
    }

    // ---- 私有方法 ----

    /**
     * 按 ID 取用户并校验当前数据范围；读操作统一走这里，避免只靠列表过滤。
     */
    private UserDO requireVisibleUser(Long id) {
        UserDO user = userMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ErrorCodeConstants.USER_NOT_EXISTS);
        }
        if (!dataScopeService.isUserVisible(id)) {
            throw new BusinessException(403, "无权操作该用户");
        }
        return user;
    }

    private void fillUserDisplayFields(List<UserDO> users) {
        if (users == null || users.isEmpty()) {
            return;
        }
        Set<Long> deptIds = users.stream().map(UserDO::getDeptId).filter(id -> id != null).collect(Collectors.toSet());
        if (!deptIds.isEmpty()) {
            List<DeptDO> depts = deptMapper.selectByIds(deptIds);
            if (depts != null) {
                Map<Long, String> deptNameMap = depts.stream().collect(Collectors.toMap(DeptDO::getId, DeptDO::getName));
                users.forEach(user -> {
                    if (user.getDeptId() != null) {
                        user.setDeptName(deptNameMap.get(user.getDeptId()));
                    }
                });
            }
        }
        Set<Long> userIdSet = users.stream().map(UserDO::getId).collect(Collectors.toSet());
        List<UserPostDO> pageLinks = userPostMapper.selectByUserIds(userIdSet);
        Map<Long, List<Long>> userPostMap = pageLinks.stream()
                .collect(Collectors.groupingBy(UserPostDO::getUserId,
                        Collectors.mapping(UserPostDO::getPostId, Collectors.toList())));
        Set<Long> postIds = pageLinks.stream().map(UserPostDO::getPostId).collect(Collectors.toSet());
        Map<Long, String> postNameMap;
        if (!postIds.isEmpty()) {
            List<PostDO> postList = postMapper.selectByIds(postIds);
            postNameMap = postList != null
                    ? postList.stream().collect(Collectors.toMap(PostDO::getId, PostDO::getPostName))
                    : Collections.emptyMap();
        } else {
            postNameMap = Collections.emptyMap();
        }
        Map<Long, Set<Long>> userRoleMap = permissionService.getUserRoleIdsMapByUserIds(userIdSet);
        users.forEach(user -> {
            user.setRoleIds(userRoleMap.getOrDefault(user.getId(), Collections.emptySet()));
            List<Long> pids = userPostMap.getOrDefault(user.getId(), Collections.emptyList());
            user.setPostIds(pids);
            if (!pids.isEmpty()) {
                user.setPostNames(pids.stream()
                        .map(postNameMap::get)
                        .filter(name -> name != null)
                        .collect(Collectors.joining("、")));
            }
        });
    }

    private void fillLoginLockFields(List<UserDO> users) {
        if (users == null || users.isEmpty()) {
            return;
        }
        List<String> usernames = users.stream()
                .map(UserDO::getUsername)
                .filter(name -> name != null && !name.isBlank())
                .map(String::trim)
                .distinct()
                .collect(Collectors.toList());
        Map<String, LoginLockStatusVO> statusMap = loginLockService.getUserLockStatusMap(usernames);
        Map<String, String> recentIpMap = findRecentLoginIpMap(usernames);
        Map<String, LoginLockStatusVO> ipStatusMap = loginLockService.getIpLockStatusMap(recentIpMap.values());
        users.forEach(user -> {
            if (user.getUsername() == null) {
                return;
            }
            String username = user.getUsername().trim();
            LoginLockStatusVO status = statusMap.get(username);
            if (status == null) {
                user.setLoginLocked(false);
                user.setLoginLockRemainSeconds(0L);
                user.setLoginFailCount(0);
            } else {
                user.setLoginLocked(status.isLocked());
                user.setLoginLockRemainSeconds(status.getRemainSeconds());
                user.setLoginFailCount(status.getFailCount());
            }
            String recentIp = recentIpMap.get(username);
            user.setLoginRecentIp(recentIp);
            if (recentIp == null) {
                user.setLoginIpLocked(false);
                user.setLoginIpLockRemainSeconds(0L);
                user.setLoginIpFailCount(0);
                return;
            }
            LoginLockStatusVO ipStatus = ipStatusMap.get(recentIp);
            if (ipStatus == null) {
                user.setLoginIpLocked(false);
                user.setLoginIpLockRemainSeconds(0L);
                user.setLoginIpFailCount(0);
                return;
            }
            user.setLoginIpLocked(ipStatus.isLocked());
            user.setLoginIpLockRemainSeconds(ipStatus.getRemainSeconds());
            user.setLoginIpFailCount(ipStatus.getFailCount());
        });
    }

    private Set<String> collectLockedUsernames() {
        Set<String> lockedUsernames = new HashSet<>(loginLockService.listLockedUsernames());
        lockedUsernames.addAll(findUsernamesByLockedIps(loginLockService.listLockedIps()));
        return lockedUsernames;
    }

    private Set<String> findUsernamesByLockedIps(Set<String> lockedIps) {
        if (lockedIps == null || lockedIps.isEmpty()) {
            return Collections.emptySet();
        }
        List<LoginLogFacade.LoginLogInfo> logs = loginLogFacade.listByIpAddresses(lockedIps);
        Set<String> result = new HashSet<>();
        Map<String, String> recentIpByUser = new HashMap<>();
        for (LoginLogFacade.LoginLogInfo log : logs) {
            if (log.username() == null || log.ipaddr() == null) {
                continue;
            }
            recentIpByUser.putIfAbsent(log.username().trim(), log.ipaddr().trim());
        }
        for (Map.Entry<String, String> entry : recentIpByUser.entrySet()) {
            if (lockedIps.contains(entry.getValue())) {
                result.add(entry.getKey());
            }
        }
        return result;
    }

    private Map<String, String> findRecentLoginIpMap(List<String> usernames) {
        if (usernames == null || usernames.isEmpty()) {
            return Collections.emptyMap();
        }
        return loginLogFacade.latestIpByUsernames(usernames);
    }

    private String findRecentLoginIp(String username) {
        if (username == null || username.isBlank()) {
            return null;
        }
        return findRecentLoginIpMap(List.of(username.trim())).get(username.trim());
    }

    private List<UserView> toViews(List<UserDO> users) {
        if (users == null || users.isEmpty()) {
            return Collections.emptyList();
        }
        return users.stream().map(this::toView).toList();
    }

    private UserView toView(UserDO user) {
        if (user == null) {
            return null;
        }
        UserView view = new UserView();
        view.setId(user.getId());
        view.setUsername(user.getUsername());
        view.setNickname(user.getNickname());
        view.setMobile(user.getMobile());
        view.setEmail(user.getEmail());
        view.setAvatar(user.getAvatar());
        view.setStatus(user.getStatus());
        view.setDeptId(user.getDeptId());
        view.setDeptName(user.getDeptName());
        view.setRoleIds(user.getRoleIds());
        view.setPostNames(user.getPostNames());
        view.setPostIds(user.getPostIds());
        view.setLoginLocked(user.getLoginLocked());
        view.setLoginLockRemainSeconds(user.getLoginLockRemainSeconds());
        view.setLoginFailCount(user.getLoginFailCount());
        view.setLoginRecentIp(user.getLoginRecentIp());
        view.setLoginIpLocked(user.getLoginIpLocked());
        view.setLoginIpLockRemainSeconds(user.getLoginIpLockRemainSeconds());
        view.setLoginIpFailCount(user.getLoginIpFailCount());
        view.setCreateTime(user.getCreateTime());
        view.setUpdateTime(user.getUpdateTime());
        return view;
    }
}
