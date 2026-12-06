package com.admin.server.modules.system.service.user.impl;

import com.admin.server.common.exception.BusinessException;
import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.modules.system.enums.ErrorCodeConstants;
import com.admin.server.framework.security.core.service.TokenService;
import com.admin.server.framework.security.core.service.SecurityUtils;
import com.admin.server.modules.system.api.user.vo.AssignRoleReqVO;
import com.admin.server.modules.system.api.user.vo.UserCreateReqVO;
import com.admin.server.modules.system.api.user.vo.UserUpdateReqVO;
import com.admin.server.modules.system.dal.dataobject.dept.DeptDO;
import com.admin.server.modules.system.dal.dataobject.loginlog.LoginLogDO;
import com.admin.server.modules.system.dal.dataobject.post.PostDO;
import com.admin.server.modules.system.dal.dataobject.permission.RoleDO;
import com.admin.server.modules.system.dal.dataobject.user.UserDO;
import com.admin.server.modules.system.dal.dataobject.user.UserPostDO;
import com.admin.server.modules.system.dal.mysql.dept.DeptMapper;
import com.admin.server.modules.system.dal.mysql.loginlog.LoginLogMapper;
import com.admin.server.modules.system.dal.mysql.permission.RoleMapper;
import com.admin.server.modules.system.dal.mysql.post.PostMapper;
import com.admin.server.modules.system.dal.mysql.user.UserMapper;
import com.admin.server.modules.system.dal.mysql.user.UserPostMapper;
import com.admin.server.modules.system.service.auth.LoginLockService;
import com.admin.server.modules.system.service.auth.vo.LoginLockStatusVO;
import com.admin.server.modules.system.service.dept.DeptService;
import com.admin.server.modules.system.service.permission.PermissionService;
import com.admin.server.modules.system.service.permission.DataScopeService;
import com.admin.server.modules.system.service.permission.event.UserPermissionChangedEvent;
import com.admin.server.modules.system.service.user.UserService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.annotation.Resource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import com.admin.server.modules.infra.framework.operlog.OperLogDiffUtils;
import com.admin.server.modules.infra.framework.operlog.OperLogContext;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class UserServiceImpl implements UserService {

    /** /list 接口最大返回条数（供下拉选择，非管理列表） */
    private static final int LIST_ALL_MAX = 2000;

    @Resource
    private UserMapper userMapper;
    @Resource
    private RoleMapper roleMapper;
    @Resource
    private DeptMapper deptMapper;
    @Resource
    private PermissionService permissionService;
    @Resource
    private DataScopeService dataScopeService;
    @Resource
    private TokenService tokenService;
    @Resource
    private UserPostMapper userPostMapper;
    @Resource
    private PostMapper postMapper;
    @Resource
    private PasswordEncoder passwordEncoder;
    @Resource
    private DeptService deptService;
    @Resource
    private LoginLockService loginLockService;
    @Resource
    private LoginLogMapper loginLogMapper;
    @Resource
    private ApplicationEventPublisher eventPublisher;

    @Resource
    private com.admin.server.modules.system.service.config.SystemConfigHelper systemConfigHelper;

    @Resource
    private com.admin.server.framework.security.core.crypto.BlindIndexService blindIndexService;

    @Override
    public List<UserDO> listAll() {
        LambdaQueryWrapper<UserDO> wrapper = new LambdaQueryWrapper<>();
        dataScopeService.applyUserScope(wrapper);
        wrapper.orderByAsc(UserDO::getId).last("LIMIT " + LIST_ALL_MAX);
        return userMapper.selectList(wrapper);
    }

    @Override
    public List<UserDO> getEnabledUserList() {
        return userMapper.selectList(new LambdaQueryWrapper<UserDO>().eq(UserDO::getStatus, 1));
    }

    @Override
    public List<UserDO> getUserList(java.util.Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        return userMapper.selectByIds(ids);
    }

    @Override
    public List<UserDO> getUserListByDeptIds(java.util.Collection<Long> deptIds) {
        if (deptIds == null || deptIds.isEmpty()) {
            return Collections.emptyList();
        }
        return userMapper.selectList(new LambdaQueryWrapper<UserDO>()
                .in(UserDO::getDeptId, deptIds));
    }

    @Override
    public PageResult<UserDO> page(PageParam pageParam, String keyword, String username, String mobile,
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
        return PageResult.of(users, page.getTotal());
    }

    @Override
    public UserDO getUserForDisplay(Long id) {
        // 纯展示读取：不套组织数据权限。调用方只取昵称/头像等公开字段，
        // 否则普通用户查看他人（如公告发布人）时会被数据范围拦截成 403。
        return id == null ? null : userMapper.selectById(id);
    }

    @Override
    public UserDO getDetail(Long id) {
        LambdaQueryWrapper<UserDO> wrapper = new LambdaQueryWrapper<UserDO>().eq(UserDO::getId, id);
        dataScopeService.applyUserScope(wrapper);
        UserDO user = userMapper.selectOne(wrapper);
        if (user == null) {
            throw new BusinessException(403, "无权查看该用户");
        }
        fillUserDisplayFields(Collections.singletonList(user));
        fillLoginLockFields(Collections.singletonList(user));
        return user;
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
            String defaultRoleCode = systemConfigHelper.getRegisterDefaultRoleCode();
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

        // 计算变更明细并记录操作日志
        List<String> diffItems = OperLogDiffUtils.diff(user, reqVO);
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

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteUser(Long id) {
        requireVisibleUser(id);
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
     * <p><b>为什么默认保留哈希：</b>回收站需要按手机号检索（{@link #recyclePage}），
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
    public PageResult<UserDO> recyclePage(PageParam pageParam, String username,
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
        return PageResult.of(users, deletedPage.getTotal());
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
        int rows = userMapper.deletePhysicalById(id);
        if (rows == 0) {
            throw new BusinessException(404, "回收站用户不存在");
        }
    }

    @Override
    public Set<Long> getRoleIds(Long userId) {
        requireVisibleUser(userId);
        return permissionService.getUserRoleIdListByUserId(userId);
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
        String plainPassword = systemConfigHelper.decryptPasswordIfEncrypted(rawPassword);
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
        List<LoginLogDO> logs = loginLogMapper.selectList(new LambdaQueryWrapper<LoginLogDO>()
                .in(LoginLogDO::getIpaddr, lockedIps)
                .isNotNull(LoginLogDO::getUsername)
                .ne(LoginLogDO::getUsername, "")
                .orderByDesc(LoginLogDO::getLoginTime));
        Set<String> result = new HashSet<>();
        Map<String, String> recentIpByUser = new HashMap<>();
        for (LoginLogDO log : logs) {
            if (log.getUsername() == null || log.getIpaddr() == null) {
                continue;
            }
            recentIpByUser.putIfAbsent(log.getUsername().trim(), log.getIpaddr().trim());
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
        List<LoginLogDO> logs = loginLogMapper.selectList(new LambdaQueryWrapper<LoginLogDO>()
                .in(LoginLogDO::getUsername, usernames)
                .isNotNull(LoginLogDO::getIpaddr)
                .ne(LoginLogDO::getIpaddr, "")
                .orderByDesc(LoginLogDO::getLoginTime));
        Map<String, String> map = new HashMap<>();
        for (LoginLogDO log : logs) {
            if (log.getUsername() == null || log.getIpaddr() == null) {
                continue;
            }
            map.putIfAbsent(log.getUsername().trim(), log.getIpaddr().trim());
        }
        return map;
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

    @Override
    public List<UserDO> searchUsersByKeyword(String keyword) {
        if (!StringUtils.hasText(keyword)) {
            return Collections.emptyList();
        }
        String search = keyword.trim();
        return userMapper.selectList(new LambdaQueryWrapper<UserDO>()
                .eq(UserDO::getDeleted, 0)
                .and(q -> q.like(UserDO::getUsername, search).or().like(UserDO::getNickname, search)));
    }

    @Override
    public List<UserDO> listUsersByUsernamesOrNicknames(java.util.Collection<String> names) {
        if (names == null || names.isEmpty()) {
            return Collections.emptyList();
        }
        return userMapper.selectList(new LambdaQueryWrapper<UserDO>()
                .eq(UserDO::getDeleted, 0)
                .and(q -> q.in(UserDO::getUsername, names).or().in(UserDO::getNickname, names)));
    }
}