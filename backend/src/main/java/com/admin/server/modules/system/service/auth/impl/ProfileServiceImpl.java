package com.admin.server.modules.system.service.auth.impl;

import com.admin.server.common.exception.BusinessException;
import com.admin.server.common.core.PageParam;
import com.admin.server.common.core.PageResult;
import com.admin.server.framework.storage.LocalFileStorage;
import com.admin.server.modules.system.api.auth.vo.*;
import com.admin.server.modules.system.dal.dataobject.dept.DeptDO;
import com.admin.server.modules.system.dal.dataobject.loginlog.LoginLogDO;
import com.admin.server.modules.system.dal.dataobject.permission.RoleDO;
import com.admin.server.modules.system.dal.dataobject.post.PostDO;
import com.admin.server.modules.system.dal.dataobject.user.UserDO;
import com.admin.server.modules.system.dal.mysql.dept.DeptMapper;
import com.admin.server.modules.system.dal.mysql.loginlog.LoginLogMapper;
import com.admin.server.modules.system.dal.mysql.permission.RoleMapper;
import com.admin.server.modules.system.dal.mysql.post.PostMapper;
import com.admin.server.modules.system.dal.mysql.user.UserMapper;
import com.admin.server.modules.system.dal.mysql.user.UserPostMapper;
import com.admin.server.modules.trade.service.email.EmailCodeService;
import com.admin.server.modules.system.service.auth.ProfileEmailPasswordService;
import com.admin.server.modules.system.service.auth.ProfileService;
import com.admin.server.modules.system.service.auth.ProfileSmsMobileBindService;
import com.admin.server.modules.system.service.auth.ProfileSmsPasswordService;
import com.admin.server.modules.system.service.dept.DeptService;
import com.admin.server.modules.system.service.config.SystemConfigHelper;
import com.admin.server.modules.system.service.permission.PermissionService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.annotation.Resource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.*;

@Service
public class ProfileServiceImpl implements ProfileService {

    private static final long AVATAR_MAX_BYTES = 2L * 1024 * 1024;
    private static final Set<String> AVATAR_EXTENSIONS =
            Set.of(".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp");

    @Resource
    private UserMapper userMapper;
    @Resource
    private DeptMapper deptMapper;
    @Resource
    private RoleMapper roleMapper;
    @Resource
    private PostMapper postMapper;
    @Resource
    private UserPostMapper userPostMapper;
    @Resource
    private LoginLogMapper loginLogMapper;
    @Resource
    private PermissionService permissionService;
    @Resource
    private PasswordEncoder passwordEncoder;
    @Resource
    private com.admin.server.framework.storage.RoutingFileStorageService routingFileStorageService;
    @Resource
    private SystemConfigHelper systemConfigHelper;
    @Resource
    private ProfileSmsPasswordService profileSmsPasswordService;
    @Resource
    private ProfileEmailPasswordService profileEmailPasswordService;
    @Resource
    private ProfileSmsMobileBindService profileSmsMobileBindService;
    @Resource
    private EmailCodeService emailCodeService;
    @Resource
    private com.admin.server.framework.security.core.crypto.BlindIndexService blindIndexService;
    @Resource
    private DeptService deptService;

    @Override
    public Map<String, Object> getProfile(Long userId) {
        UserDO user = requireUser(userId);
        return buildProfileMap(user);
    }

    private void checkDemoUser(UserDO user) {
        if (user != null && "zhangsan".equalsIgnoreCase(user.getUsername())) {
            throw new BusinessException(403, "演示体验账号禁止修改密码与绑定资料");
        }
    }

    @Override
    public void updateProfile(Long userId, ProfileUpdateReqVO reqVO) {
        UserDO user = requireUser(userId);
        checkDemoUser(user);
        String previousNickname = user.getNickname();
        if (StringUtils.hasText(reqVO.getNickname())) {
            user.setNickname(reqVO.getNickname().trim());
        }
        if (reqVO.getEmail() != null) {
            String email = reqVO.getEmail().trim();
            if (StringUtils.hasText(email)) {
                // 邮箱在库中是随机化密文，等值查询改走盲索引
                UserDO exist = userMapper.selectOne(new LambdaQueryWrapper<UserDO>()
                        .in(UserDO::getEmailHash, blindIndexService.generateCandidates(email))
                        .ne(UserDO::getId, userId)
                        .eq(UserDO::getDeleted, 0));
                if (exist != null) {
                    throw new BusinessException(400, "邮箱已被其他账号使用");
                }
                // 同步写入盲索引，保证后续查询能命中
                user.setEmailHash(blindIndexService.generate(email));
            }
            user.setEmail(email);
        }
        if (reqVO.getAvatar() != null) {
            user.setAvatar(reqVO.getAvatar());
        }
        userMapper.updateById(user);
        // 清空邮箱时 generate() 返回 null，updateById 的 NOT_NULL 策略会跳过，
        // 造成 email 已置空但 email_hash 仍是旧值，该邮箱被唯一索引永久占用。
        // 因此盲索引必须用 UpdateWrapper 显式写入（允许 null）。
        if (reqVO.getEmail() != null) {
            userMapper.update(null, new LambdaUpdateWrapper<UserDO>()
                    .eq(UserDO::getId, userId)
                    .set(UserDO::getEmailHash, blindIndexService.generate(reqVO.getEmail().trim())));
        }
        if (StringUtils.hasText(reqVO.getNickname())) {
            try {
                if (cn.dev33.satoken.stp.StpUtil.isLogin()) {
                    cn.dev33.satoken.stp.StpUtil.getSession().set(
                            com.admin.server.framework.security.core.service.TokenService.SESSION_NICKNAME,
                            user.getNickname());
                }
            } catch (Exception ignored) {
            }
            deptService.syncLeaderByUserId(userId, previousNickname, user.getNickname());
        }
    }

    @Override
    public String sendMobileBindSmsCode(Long userId, ProfileMobileBindSmsCodeReqVO reqVO, String clientIp) {
        checkDemoUser(requireUser(userId));
        return profileSmsMobileBindService.sendBindCode(
                userId, reqVO.getMobile(), clientIp, reqVO.getUuid(), reqVO.getCode());
    }

    @Override
    public void bindMobile(Long userId, ProfileMobileBindReqVO reqVO) {
        UserDO user = requireUser(userId);
        checkDemoUser(user);
        String err = profileSmsMobileBindService.bindMobile(userId, user, reqVO.getMobile(), reqVO.getSmsCode());
        if (err != null) {
            throw new BusinessException(400, err);
        }
        userMapper.updateById(user);
    }

    @Override
    public String sendEmailBindCode(Long userId, ProfileEmailCodeReqVO reqVO) {
        checkDemoUser(requireUser(userId));
        if (reqVO == null || !StringUtils.hasText(reqVO.getEmail())) {
            return "新邮箱不能为空";
        }
        String newEmail = reqVO.getEmail().trim();
        UserDO exist = userMapper.selectOne(new LambdaQueryWrapper<UserDO>()
                .in(UserDO::getEmailHash, blindIndexService.generateCandidates(newEmail))
                .ne(UserDO::getId, userId)
                .eq(UserDO::getDeleted, 0));
        if (exist != null) {
            return "该邮箱已被其他账号使用";
        }
        return emailCodeService.sendEmailCode(newEmail);
    }

    @Override
    public void bindEmail(Long userId, ProfileEmailBindReqVO reqVO) {
        UserDO user = requireUser(userId);
        checkDemoUser(user);
        if (reqVO == null || !StringUtils.hasText(reqVO.getEmail()) || !StringUtils.hasText(reqVO.getCode())) {
            throw new BusinessException(400, "邮箱和验证码不能为空");
        }
        String newEmail = reqVO.getEmail().trim();
        String code = reqVO.getCode().trim();

        UserDO exist = userMapper.selectOne(new LambdaQueryWrapper<UserDO>()
                .in(UserDO::getEmailHash, blindIndexService.generateCandidates(newEmail))
                .ne(UserDO::getId, userId)
                .eq(UserDO::getDeleted, 0));
        if (exist != null) {
            throw new BusinessException(400, "该邮箱已被其他账号使用");
        }

        String err = emailCodeService.verifyEmailCode(newEmail, code);
        if (err != null) {
            throw new BusinessException(400, err);
        }

        user.setEmail(newEmail);
        user.setEmailHash(blindIndexService.generate(newEmail));
        userMapper.updateById(user);
    }

    @Override
    public void changePassword(Long userId, ChangePasswordReqVO reqVO) {
        UserDO user = requireUser(userId);
        checkDemoUser(user);
        if (!StringUtils.hasText(reqVO.getOldPassword()) || !StringUtils.hasText(reqVO.getNewPassword())) {
            throw new BusinessException(400, "请填写原密码和新密码");
        }
        // 口令可能在传输层用 SM2 加密，统一在后端解密后再做长度与一致性校验，
        // 否则密文长度会被误判成“密码过长”，旧密码也永远匹配不上。
        String oldPassword = systemConfigHelper.decryptPasswordIfEncrypted(reqVO.getOldPassword());
        String newPassword = systemConfigHelper.decryptPasswordIfEncrypted(reqVO.getNewPassword());
        String confirmPassword = StringUtils.hasText(reqVO.getConfirmPassword())
                ? systemConfigHelper.decryptPasswordIfEncrypted(reqVO.getConfirmPassword())
                : null;

        int minLen = systemConfigHelper.getRegisterMinPasswordLength();
        if (newPassword.length() < minLen) {
            throw new BusinessException(400, "新密码长度不能少于 " + minLen + " 位");
        }
        if (Objects.equals(oldPassword, newPassword)) {
            throw new BusinessException(400, "新密码不能与原密码相同");
        }
        if (confirmPassword != null && !Objects.equals(newPassword, confirmPassword)) {
            throw new BusinessException(400, "两次输入的新密码不一致");
        }
        if (!passwordEncoder.matches(oldPassword, user.getPassword())) {
            throw new BusinessException(400, "原密码不正确");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        userMapper.updateById(user);
    }

    @Override
    public String sendPasswordResetSmsCode(Long userId, ProfilePasswordSmsCodeReqVO reqVO, String clientIp) {
        UserDO user = requireUser(userId);
        checkDemoUser(user);
        return profileSmsPasswordService.sendResetCode(user, clientIp, reqVO.getUuid(), reqVO.getCode(), "profile");
    }

    @Override
    public void resetPasswordBySms(Long userId, ProfilePasswordSmsResetReqVO reqVO) {
        UserDO user = requireUser(userId);
        checkDemoUser(user);
        String err = profileSmsPasswordService.resetPasswordBySms(
                user, reqVO.getSmsCode(), reqVO.getNewPassword(), reqVO.getConfirmPassword());
        if (err != null) {
            throw new BusinessException(400, err);
        }
        userMapper.updateById(user);
    }

    @Override
    public String sendPasswordResetEmailCode(Long userId) {
        UserDO user = requireUser(userId);
        checkDemoUser(user);
        return profileEmailPasswordService.sendResetCode(user);
    }

    @Override
    public void resetPasswordByEmail(Long userId, ProfilePasswordEmailResetReqVO reqVO) {
        UserDO user = requireUser(userId);
        checkDemoUser(user);
        String err = profileEmailPasswordService.resetPasswordByEmail(
                user, reqVO.getEmailCode(), reqVO.getNewPassword(), reqVO.getConfirmPassword());
        if (err != null) {
            throw new BusinessException(400, err);
        }
    }

    @Override
    public String uploadAvatar(Long userId, MultipartFile file) {
        UserDO user = requireUser(userId);
        checkDemoUser(user);
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "请选择图片文件");
        }
        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw new BusinessException(400, "仅支持上传图片作为头像");
        }
        if (file.getSize() > AVATAR_MAX_BYTES) {
            throw new BusinessException(400, "头像大小不能超过 2MB");
        }
        String extension = LocalFileStorage.getSuffix(file.getOriginalFilename()).toLowerCase(Locale.ROOT);
        if (!AVATAR_EXTENSIONS.contains(extension)) {
            throw new BusinessException(400, "头像仅支持 jpg、jpeg、png、gif、webp、bmp 格式");
        }

        // 规范化对象存储 ObjectKey: users/{username}/avatar/avatar_{hash}.{ext}
        String objectKey = com.admin.server.framework.storage.StorageObjectKeyBuilder.userAvatar(
                user.getId(), user.getUsername(), file.getOriginalFilename());

        String storageType = routingFileStorageService.getStorageType();
        String bucketName = resolveActiveBucket(storageType);

        boolean uploaded = false;
        try {
            String url = routingFileStorageService.uploadFile(bucketName, objectKey, file.getInputStream(), contentType);
            uploaded = true;
            user.setAvatar(url);
            int rows = userMapper.updateById(user);
            if (rows == 0) {
                throw new BusinessException(500, "头像保存失败");
            }
            return url;
        } catch (IOException e) {
            throw new BusinessException(500, "头像上传失败: " + e.getMessage());
        } catch (RuntimeException e) {
            if (uploaded) {
                try {
                    routingFileStorageService.deleteFileForRecord(storageType, bucketName, objectKey);
                } catch (Exception cleanupError) {
                    // 清理失败只记录日志，避免覆盖原始异常
                }
            }
            throw e;
        }
    }

    private String resolveActiveBucket(String storageType) {
        com.admin.server.framework.storage.StorageConfig cfg = routingFileStorageService.getCurrentConfig();
        if (cfg == null) return "wu-admin";
        return switch (storageType.toLowerCase()) {
            case "minio" -> StringUtils.hasText(cfg.getMinioBucket()) ? cfg.getMinioBucket() : "wu-admin";
            case "cos" -> StringUtils.hasText(cfg.getCosBucket()) ? cfg.getCosBucket() : "wu-admin";
            case "oss" -> StringUtils.hasText(cfg.getOssBucket()) ? cfg.getOssBucket() : "wu-admin";
            default -> "wu-admin";
        };
    }

    @Override
    public PageResult<LoginLogDO> myLoginLogs(Long userId, PageParam pageParam) {
        UserDO user = requireUser(userId);
        Page<LoginLogDO> page = loginLogMapper.selectPage(
                new Page<>(pageParam.getPageNo(), pageParam.getPageSize()),
                loginLogScope(user).orderByDesc(LoginLogDO::getLoginTime));
        return PageResult.of(page.getRecords(), page.getTotal());
    }

    private UserDO requireUser(Long userId) {
        UserDO user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }
        return user;
    }

    private LambdaQueryWrapper<LoginLogDO> loginLogScope(UserDO user) {
        return new LambdaQueryWrapper<LoginLogDO>()
                .and(w -> w.eq(LoginLogDO::getUserId, user.getId())
                        .or()
                        .eq(LoginLogDO::getUsername, user.getUsername()));
    }

    private Map<String, Object> buildProfileMap(UserDO user) {
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("userId", user.getId());
        profile.put("username", user.getUsername());
        profile.put("nickname", user.getNickname());
        profile.put("mobile", user.getMobile());
        profile.put("email", user.getEmail());
        profile.put("avatar", user.getAvatar());
        profile.put("status", user.getStatus());
        profile.put("deptId", user.getDeptId());
        profile.put("createTime", user.getCreateTime());
        profile.put("updateTime", user.getUpdateTime());
        profile.put("minPasswordLength", systemConfigHelper.getRegisterMinPasswordLength());

        if (user.getDeptId() != null) {
            DeptDO dept = deptMapper.selectById(user.getDeptId());
            profile.put("deptName", dept != null ? dept.getName() : null);
        } else {
            profile.put("deptName", null);
        }

        Set<Long> roleIds = permissionService.getUserRoleIdListByUserId(user.getId());
        profile.put("roleIds", roleIds);
        if (!roleIds.isEmpty()) {
            List<RoleDO> roles = roleMapper.selectByIds(roleIds);
            if (roles != null) {
                profile.put("roleNames", roles.stream().map(RoleDO::getName).toList());
                profile.put("roleCodes", roles.stream().map(RoleDO::getCode).toList());
            } else {
                profile.put("roleNames", Collections.emptyList());
                profile.put("roleCodes", Collections.emptyList());
            }
        } else {
            profile.put("roleNames", Collections.emptyList());
            profile.put("roleCodes", Collections.emptyList());
        }

        List<Long> postIds = userPostMapper.selectPostIdsByUserId(user.getId());
        profile.put("postIds", postIds);
        if (!postIds.isEmpty()) {
            List<PostDO> posts = postMapper.selectByIds(postIds);
            if (posts != null) {
                profile.put("postNames", posts.stream().map(PostDO::getPostName).toList());
            } else {
                profile.put("postNames", Collections.emptyList());
            }
        } else {
            profile.put("postNames", Collections.emptyList());
        }

        LoginLogDO lastLogin = loginLogMapper.selectOne(loginLogScope(user)
                .eq(LoginLogDO::getStatus, 0)
                .orderByDesc(LoginLogDO::getLoginTime)
                .last("LIMIT 1"));
        if (lastLogin != null) {
            profile.put("lastLoginTime", lastLogin.getLoginTime());
            profile.put("lastLoginIp", lastLogin.getIpaddr());
            profile.put("lastLoginLocation", lastLogin.getLoginLocation());
        }
        return profile;
    }
}
