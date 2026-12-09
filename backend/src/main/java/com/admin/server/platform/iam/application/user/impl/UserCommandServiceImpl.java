package com.admin.server.platform.iam.application.user.impl;

import com.admin.server.common.exception.BusinessException;
import com.admin.server.framework.log.core.OperLogContext;
import com.admin.server.framework.log.core.OperLogDiffUtils;
import com.admin.server.framework.security.core.crypto.BlindIndexService;
import com.admin.server.framework.security.core.service.TokenService;
import com.admin.server.platform.config.api.AuthConfigPort;
import com.admin.server.platform.config.api.LoginLogFacade;
import com.admin.server.platform.iam.api.UserPermissionChangedEvent;
import com.admin.server.platform.iam.application.ErrorCodeConstants;
import com.admin.server.platform.iam.application.auth.LoginLockService;
import com.admin.server.platform.iam.application.dept.DeptService;
import com.admin.server.platform.iam.application.permission.DataScopeService;
import com.admin.server.platform.iam.application.permission.PermissionService;
import com.admin.server.platform.iam.application.user.UserCommandService;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.PostMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.RoleMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserPostMapper;
import com.admin.server.platform.iam.infrastructure.persistence.po.DeptDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.PostDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.RoleDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserPostDO;
import com.admin.server.platform.iam.interfaces.vo.AssignRoleReqVO;
import com.admin.server.platform.iam.interfaces.vo.UserCreateReqVO;
import com.admin.server.platform.iam.interfaces.vo.UserUpdateReqVO;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * 用户写服务实现：用户创建、修改、删除、恢复及账号状态类操作。
 */
@Service
public class UserCommandServiceImpl implements UserCommandService {

    private final UserMapper userMapper;
    private final RoleMapper roleMapper;
    private final PermissionService permissionService;
    private final DataScopeService dataScopeService;
    private final TokenService tokenService;
    private final UserPostMapper userPostMapper;
    private final PasswordEncoder passwordEncoder;
    private final DeptService deptService;
    private final LoginLockService loginLockService;
    private final LoginLogFacade loginLogFacade;
    private final ApplicationEventPublisher eventPublisher;
    private final AuthConfigPort authConfigPort;
    private final BlindIndexService blindIndexService;
    private final PostMapper postMapper;

    public UserCommandServiceImpl(UserMapper userMapper,
                                  RoleMapper roleMapper,
                                  PermissionService permissionService,
                                  DataScopeService dataScopeService,
                                  TokenService tokenService,
                                  UserPostMapper userPostMapper,
                                  PasswordEncoder passwordEncoder,
                                  DeptService deptService,
                                  LoginLockService loginLockService,
                                  LoginLogFacade loginLogFacade,
                                  ApplicationEventPublisher eventPublisher,
                                  AuthConfigPort authConfigPort,
                                  BlindIndexService blindIndexService,
                                  PostMapper postMapper) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.permissionService = permissionService;
        this.dataScopeService = dataScopeService;
        this.tokenService = tokenService;
        this.userPostMapper = userPostMapper;
        this.passwordEncoder = passwordEncoder;
        this.deptService = deptService;
        this.loginLockService = loginLockService;
        this.loginLogFacade = loginLogFacade;
        this.eventPublisher = eventPublisher;
        this.authConfigPort = authConfigPort;
        this.blindIndexService = blindIndexService;
        this.postMapper = postMapper;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long createUser(UserCreateReqVO reqVO) {
        requireVisibleDept(reqVO.getDeptId());
        UserDO user = new UserDO();
        user.setUsername(reqVO.getUsername());
        // 后台创建用户同样支持 SM2 密文口令，解密后再校验明文长度并哈希
        String plainPassword = decryptAndValidatePassword(reqVO.getPassword(), "密码不能为空");
        user.setPassword(passwordEncoder.encode(plainPassword));
        user.setNickname(reqVO.getNickname());
        user.setMobile(reqVO.getMobile());
        user.setEmail(reqVO.getEmail());
        user.setMobileHash(blindIndexService.generate(reqVO.getMobile()));
        user.setEmailHash(blindIndexService.generate(reqVO.getEmail()));
        user.setStatus(1);
        user.setDeptId(reqVO.getDeptId());
        userMapper.insert(user);
        Long assignRoleId = reqVO.getRoleId();
        if (assignRoleId == null) {
            String defaultRoleCode = authConfigPort.getRegisterDefaultRoleCode();
            RoleDO defaultRole = roleMapper.selectOne(new LambdaQueryWrapper<RoleDO>()
                    .eq(RoleDO::getCode, defaultRoleCode)
                    .eq(RoleDO::getDeleted, 0));
            if (defaultRole != null) {
                assignRoleId = defaultRole.getId();
            }
        }
        if (assignRoleId != null) {
            permissionService.assignUserRole(user.getId(), Collections.singleton(assignRoleId));
        }
        saveUserPosts(user.getId(), reqVO.getPostIds());
        return user.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateUser(UserUpdateReqVO reqVO) {
        UserDO user = requireVisibleUser(reqVO.getId());
        requireVisibleDept(reqVO.getDeptId());

        // 补齐旧岗位：不查出来旧值恒为 null，会把「未调整岗位」误报成「空 -> []」
        user.setPostIds(userPostMapper.selectPostIdsByUserId(user.getId()));
        // deptId 为空表示本次不调整部门（updateById 也会跳过 null），先对齐旧值避免日志误报「部门: xx -> 无」
        if (reqVO.getDeptId() == null) {
            reqVO.setDeptId(user.getDeptId());
        }

        // 部门与岗位按名称展示，避免日志里出现「部门ID: 2 -> 3」「岗位列表: 空 -> []」
        Map<String, Function<Object, String>> formatters = new HashMap<>();
        formatters.put("deptId", this::deptLogName);
        formatters.put("postIds", this::postLogNames);
        List<String> diffItems = OperLogDiffUtils.diff(user, reqVO, formatters);
        if (!diffItems.isEmpty()) {
            OperLogContext.setDiffItems(diffItems);
            OperLogContext.setAction("修改用户「" + user.getUsername() + "」: " + String.join("；", diffItems));
        }

        String previousNickname = user.getNickname();
        user.setNickname(reqVO.getNickname());
        user.setMobile(reqVO.getMobile());
        user.setEmail(reqVO.getEmail());
        user.setStatus(reqVO.getStatus());
        user.setDeptId(reqVO.getDeptId());
        userMapper.updateById(user);
        // 盲索引必须单独用 UpdateWrapper 更新，不能依赖 updateById：
        // 清空手机号/邮箱时 generate() 返回 null，而 updateById 走默认 NOT_NULL 策略会跳过
        // null 字段，导致 mobile 变成空串但 mobile_hash 仍保留旧值 —— 该号码会被唯一索引
        // 永久占用，其他账号再也绑不上（Duplicate entry for key 'sys_user.uk_mobile_hash'）。
        syncBlindIndex(user.getId(), reqVO.getMobile(), reqVO.getEmail());
        deptService.syncLeaderByUserId(user.getId(), previousNickname, user.getNickname());
        if (reqVO.getRoleId() != null) {
            permissionService.assignUserRole(user.getId(), Collections.singleton(reqVO.getRoleId()));
        }
        saveUserPosts(user.getId(), reqVO.getPostIds());
        // 昵称/部门等资料变更，通知下游失效该用户的上下文缓存（角色分支内 assignUserRole 已发布，重复发布仅多一次幂等删键）
        eventPublisher.publishEvent(new UserPermissionChangedEvent(user.getId()));
    }

    /** 操作日志中的部门展示：ID 转为部门名称，部门不存在时给出明确提示 */
    private String deptLogName(Object value) {
        if (value == null) {
            return "无";
        }
        Long deptId = parseLongValue(value);
        if (deptId == null) {
            return String.valueOf(value);
        }
        DeptDO dept = deptService.getById(deptId);
        return dept != null && StringUtils.hasText(dept.getName()) ? dept.getName() : "未知部门";
    }

    /** 操作日志中的岗位展示：ID 列表转为岗位名称，空列表统一显示「空」 */
    private String postLogNames(Object value) {
        if (!(value instanceof Collection<?> raw) || raw.isEmpty()) {
            return "空";
        }
        List<Long> postIds = raw.stream()
                .map(this::parseLongValue)
                .filter(java.util.Objects::nonNull)
                .toList();
        if (postIds.isEmpty()) {
            return "空";
        }
        List<PostDO> posts = postMapper.selectByIds(postIds);
        if (posts == null || posts.isEmpty()) {
            return "未知岗位";
        }
        String names = posts.stream()
                .map(PostDO::getPostName)
                .filter(StringUtils::hasText)
                .collect(java.util.stream.Collectors.joining("、"));
        return names.isEmpty() ? "未知岗位" : names;
    }

    private Long parseLongValue(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteUser(Long id) {
        UserDO user = requireVisibleUser(id);
        OperLogContext.setAction("删除用户「" + OperLogContext.displayName(user.getUsername(), id) + "」");
        userPostMapper.deleteByUserId(id);
        releaseBlindIndexOnDelete(id);
        userMapper.deleteById(id);
    }

    /**
     * 软删除时处理盲索引列。
     *
     * <p><b>唯一键设计前提：</b>{@code uk_mobile_hash(mobile_hash, deleted)} 与
     * {@code uk_email_hash(email_hash, deleted)} 把 {@code deleted} 纳入唯一键。
     * 因此「未删除」的行之间哈希仍互斥（保证号码不重复绑定），
     * 而「已删除」的行只要彼此哈希不同就不会冲突。</p>
     *
     * <p><b>为什么默认保留哈希：</b>回收站需要按手机号检索（回收站分页），
     * 且恢复时可以直接复用原哈希，不必重新解密重算。若删除即置 NULL，
     * 回收站的手机号筛选会永远查不到数据。</p>
     *
     * <p><b>什么情况下降级置空：</b>同一个号码可能被删除多次（A 删除后 B 绑定同一号码再删除），
     * 此时两行的 {@code (hash, 1)} 完全相同会撞唯一键。这种情况下只把本行哈希置空，
     * 保留最早那条已删除记录的哈希，回收站仍能通过号码检索到它。</p>
     *
     * <p><b>为什么必须用 UpdateWrapper：</b>实体更新走 MyBatis-Plus 默认 NOT_NULL 策略，
     * 无法把字段显式置为 null。</p>
     *
     * @param userId 待删除的用户 ID
     */
    private void releaseBlindIndexOnDelete(Long userId) {
        if (userId == null) {
            return;
        }
        UserDO current = userMapper.selectById(userId);
        if (current == null) {
            return;
        }
        String mobileHash = current.getMobileHash();
        String emailHash = current.getEmailHash();

        // 同号码/邮箱已被其他已删除记录占用时，本行必须置空，否则撞 (hash, deleted=1) 唯一键
        boolean mobileConflict = mobileHash != null
                && userMapper.countDeletedByMobileHash(mobileHash, userId) > 0;
        boolean emailConflict = emailHash != null
                && userMapper.countDeletedByEmailHash(emailHash, userId) > 0;

        if (!mobileConflict && !emailConflict) {
            // 无冲突：保留哈希，回收站可按号码检索，恢复时直接复用
            return;
        }
        userMapper.update(null, new LambdaUpdateWrapper<UserDO>()
                .eq(UserDO::getId, userId)
                .set(mobileConflict, UserDO::getMobileHash, null)
                .set(emailConflict, UserDO::getEmailHash, null));
    }

    /**
     * 同步盲索引列（必须用 UpdateWrapper 显式写入，允许写 NULL）。
     *
     * <p>清空手机号/邮箱时 {@code generate()} 返回 null，若走 {@code updateById}
     * 会被 NOT_NULL 策略跳过，造成明文列已清空、哈希列仍残留旧值，
     * 该号码被唯一索引永久占用。</p>
     *
     * @param userId 用户 ID
     * @param mobile 手机号明文（可为空，表示清空）
     * @param email  邮箱明文（可为空，表示清空）
     */
    private void syncBlindIndex(Long userId, String mobile, String email) {
        if (userId == null) {
            return;
        }
        userMapper.update(null, new LambdaUpdateWrapper<UserDO>()
                .eq(UserDO::getId, userId)
                .set(UserDO::getMobileHash, blindIndexService.generate(mobile))
                .set(UserDO::getEmailHash, blindIndexService.generate(email)));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void restore(Long id) {
        UserDO deleted = userMapper.selectDeletedById(id);
        if (deleted == null) {
            throw new BusinessException(404, "回收站用户不存在");
        }
        if (!dataScopeService.isDeptVisible(deleted.getDeptId())) {
            throw new BusinessException(403, "无权恢复该用户");
        }
        OperLogContext.setAction("恢复用户「" + OperLogContext.displayName(deleted.getUsername(), id) + "」");
        // 恢复前必须保证盲索引可用，否则该账号恢复后无法用手机号/邮箱登录，
        // 也无法被按号码检索到（查询全部走 mobile_hash / email_hash）。
        // 两种情况会缺失哈希：①删除时因同号码二次删除撞唯一键被降级置空；
        // ②历史数据在字段加密升级前就已被删除。
        // 这里用已解密的明文重算；同时先校验号码是否已被未删除账号占用，
        // 避免恢复后撞 uk_mobile_hash 唯一键导致事务失败。
        ensureBlindIndexRestorable(id, deleted);
        int rows = userMapper.restoreById(id);
        if (rows == 0) {
            throw new BusinessException(404, "回收站用户不存在");
        }
    }

    /**
     * 恢复前重建缺失的盲索引，并校验号码占用冲突。
     *
     * @param userId  待恢复用户 ID
     * @param deleted 回收站记录（{@code mobile}/{@code email} 已由 typeHandler 解密为明文）
     */
    private void ensureBlindIndexRestorable(Long userId, UserDO deleted) {
        String mobileHash = deleted.getMobileHash();
        String emailHash = deleted.getEmailHash();
        if (mobileHash == null && StringUtils.hasText(deleted.getMobile())) {
            mobileHash = blindIndexService.generate(deleted.getMobile());
            if (mobileHash != null && userMapper.countDeletedByMobileHash(mobileHash, userId) == 0) {
                // 仅在未删除账号中检查占用；已删除行之间不构成阻塞
                Long occupied = countActiveByMobileHash(mobileHash);
                if (occupied != null) {
                    throw new BusinessException(400, "该用户的手机号已被其他账号占用，请先处理后再恢复");
                }
            }
        }
        if (emailHash == null && StringUtils.hasText(deleted.getEmail())) {
            emailHash = blindIndexService.generate(deleted.getEmail());
            if (emailHash != null && userMapper.countDeletedByEmailHash(emailHash, userId) == 0) {
                Long occupied = countActiveByEmailHash(emailHash);
                if (occupied != null) {
                    throw new BusinessException(400, "该用户的邮箱已被其他账号占用，请先处理后再恢复");
                }
            }
        }
        if (!java.util.Objects.equals(mobileHash, deleted.getMobileHash())
                || !java.util.Objects.equals(emailHash, deleted.getEmailHash())) {
            userMapper.update(null, new LambdaUpdateWrapper<UserDO>()
                    .eq(UserDO::getId, userId)
                    .set(UserDO::getMobileHash, mobileHash)
                    .set(UserDO::getEmailHash, emailHash));
        }
    }

    /** 查询未删除账号中占用该手机号盲索引的用户 ID（无则返回 null） */
    private Long countActiveByMobileHash(String mobileHash) {
        UserDO exist = userMapper.selectOne(new LambdaQueryWrapper<UserDO>()
                .eq(UserDO::getMobileHash, mobileHash)
                .eq(UserDO::getDeleted, 0)
                .select(UserDO::getId)
                .last("LIMIT 1"));
        return exist == null ? null : exist.getId();
    }

    /** 查询未删除账号中占用该邮箱盲索引的用户 ID（无则返回 null） */
    private Long countActiveByEmailHash(String emailHash) {
        UserDO exist = userMapper.selectOne(new LambdaQueryWrapper<UserDO>()
                .eq(UserDO::getEmailHash, emailHash)
                .eq(UserDO::getDeleted, 0)
                .select(UserDO::getId)
                .last("LIMIT 1"));
        return exist == null ? null : exist.getId();
    }

    @Override
    public void deletePermanent(Long id) {
        UserDO deleted = userMapper.selectDeletedById(id);
        if (deleted == null) {
            throw new BusinessException(404, "回收站用户不存在");
        }
        if (!dataScopeService.isDeptVisible(deleted.getDeptId())) {
            throw new BusinessException(403, "无权删除该用户");
        }
        OperLogContext.setAction("彻底删除用户「" + OperLogContext.displayName(deleted.getUsername(), id) + "」");
        int rows = userMapper.deletePhysicalById(id);
        if (rows == 0) {
            throw new BusinessException(404, "回收站用户不存在");
        }
    }

    @Override
    public void assignRole(AssignRoleReqVO reqVO) {
        requireVisibleUser(reqVO.getUserId());
        permissionService.assignUserRole(reqVO.getUserId(), reqVO.getRoleIds());
    }

    @Override
    public void updateStatus(Long id, Integer status) {
        UserDO user = requireVisibleUser(id);
        user.setStatus(status);
        userMapper.updateById(user);
    }

    @Override
    public void resetPassword(Long id, String rawPassword) {
        UserDO user = requireVisibleUser(id);
        // 后台重置密码同样可能收到 SM2 密文，先解密再校验明文长度并哈希
        String plainPassword = decryptAndValidatePassword(rawPassword, "新密码不能为空");
        user.setPassword(passwordEncoder.encode(plainPassword));
        userMapper.updateById(user);
    }

    /**
     * 解密前端可能提交的 SM2 密文口令，并按明文规则校验长度。
     * 明文长度规则与前端表单保持一致：6~50 个字符。
     */
    private String decryptAndValidatePassword(String rawPassword, String emptyMessage) {
        String plainPassword = authConfigPort.decryptPasswordIfEncrypted(rawPassword);
        if (!StringUtils.hasText(plainPassword)) {
            throw new BusinessException(400, emptyMessage);
        }
        if (plainPassword.length() < 6 || plainPassword.length() > 50) {
            throw new BusinessException(400, "密码长度 6~50 个字符");
        }
        return plainPassword;
    }

    @Override
    public void kickOut(Long userId) {
        requireVisibleUser(userId);
        tokenService.removeToken(userId);
    }

    @Override
    public void unlockLogin(Long id) {
        UserDO user = requireVisibleUser(id);
        if (user.getUsername() == null || user.getUsername().isBlank()) {
            throw new BusinessException(400, "用户名为空，无法解除锁定");
        }
        loginLockService.unlockUser(user.getUsername());
        String recentIp = findRecentLoginIp(user.getUsername());
        if (recentIp != null) {
            loginLockService.unlockIp(recentIp);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handleRegisterAudit(Long userId, boolean approved) {
        if (userId == null) {
            return;
        }
        UserDO user = userMapper.selectById(userId);
        if (user == null || user.getStatus() == null || user.getStatus() != 2) {
            return;
        }
        if (approved) {
            user.setStatus(1);
            userMapper.updateById(user);
        } else {
            user.setStatus(3);
            userMapper.updateById(user);
            permissionService.assignUserRole(user.getId(), Collections.emptySet());
            userPostMapper.deleteByUserId(user.getId());
            userMapper.deleteById(user.getId());
        }
    }

    // ---- 私有方法 ----

    /**
     * 按 ID 取用户并校验当前数据范围；写操作统一走这里，避免只靠列表过滤。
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

    /**
     * 校验目标部门在当前数据范围内；null 表示不调整部门。
     */
    private void requireVisibleDept(Long deptId) {
        if (deptId == null) {
            return;
        }
        if (!dataScopeService.isDeptVisible(deptId)) {
            throw new BusinessException(403, "无权将用户归属到该部门");
        }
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

    private void saveUserPosts(Long userId, List<Long> postIds) {
        userPostMapper.deleteByUserId(userId);
        if (postIds == null || postIds.isEmpty()) {
            return;
        }
        for (Long postId : postIds) {
            if (postId == null) {
                continue;
            }
            UserPostDO link = new UserPostDO();
            link.setUserId(userId);
            link.setPostId(postId);
            userPostMapper.insert(link);
        }
    }
}
