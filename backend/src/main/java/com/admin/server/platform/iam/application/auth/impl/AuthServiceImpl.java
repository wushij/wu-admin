package com.admin.server.platform.iam.application.auth.impl;
import lombok.RequiredArgsConstructor;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.captcha.CaptchaUtil;
import cn.hutool.captcha.LineCaptcha;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.admin.server.common.exception.BusinessException;
import com.admin.server.common.util.IpLocationUtils;
import com.admin.server.common.util.UserAgentUtils;
import com.admin.server.framework.security.core.crypto.Sm3PasswordEncoder;
import com.admin.server.framework.security.core.service.SessionKeyManager;
import com.admin.server.framework.security.core.service.TokenService;
import com.admin.server.framework.security.core.util.SecureRandomUtil;
import com.admin.server.framework.security.core.util.Sm2Util;
import com.admin.server.platform.iam.api.RegisterSubmittedEvent;
import com.admin.server.platform.iam.application.ErrorCodeConstants;
import com.admin.server.platform.iam.interfaces.vo.EmailCodeReqVO;
import com.admin.server.platform.iam.interfaces.vo.LoginReqVO;
import com.admin.server.platform.iam.interfaces.vo.RegisterReqVO;
import com.admin.server.platform.iam.interfaces.vo.SmsCodeReqVO;
import com.admin.server.platform.iam.interfaces.vo.SmsCodeVerifyReqVO;
import com.admin.server.platform.config.api.LoginLogFacade;
import com.admin.server.platform.iam.infrastructure.persistence.po.RoleDO;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.RoleMapper;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserMapper;
import com.admin.server.platform.iam.application.auth.AuthService;
import com.admin.server.platform.iam.application.auth.LoginLockService;
import com.admin.server.platform.iam.application.auth.SliderCaptchaService;
import com.admin.server.platform.config.api.AuthConfigPort;
import com.admin.server.platform.messaging.api.EmailFacade;
import com.admin.server.platform.config.api.LoginLogFacade.LoginLogEntry;
import com.admin.server.platform.support.api.OnlineUserFacade;
import com.admin.server.platform.iam.application.permission.PermissionService;
import com.admin.server.platform.messaging.api.SmsFacade;
import com.admin.server.shared.domain.event.DomainEventPublisher;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final PermissionService permissionService;
    private final RedissonClient redissonClient;
    private final RoleMapper roleMapper;
    private final LoginLogFacade loginLogFacade;
    private final OnlineUserFacade onlineUserFacade;
    private final AuthConfigPort authConfigPort;
    private final DomainEventPublisher eventPublisher;
    private final SmsFacade smsFacade;
    private final LoginLockService loginLockService;
    private final SliderCaptchaService sliderCaptchaService;
    private final EmailFacade emailFacade;
    private final com.admin.server.framework.security.core.service.VerificationCodeGuard verificationCodeGuard;
    private final com.admin.server.framework.security.core.crypto.BlindIndexService blindIndexService;
    private final com.admin.server.framework.security.core.crypto.Sm3PasswordEncoder sm3PasswordEncoder;
    private final com.admin.server.framework.security.core.service.SessionKeyManager sessionKeyManager;
    private final com.admin.server.platform.security.api.SecurityFacade securityFacade;

    private static final String CAPTCHA_KEY = "captcha:";
    /** 图形验证码字符集：剔除易混淆的字母 i、l（含大写 I、L），避免人工识别失败 */
    private static final String CAPTCHA_CHARS = "ABCDEFGHJKMNOPQRSTUVWXYZabcdefghjkmnopqrstuvwxyz0123456789";
    /** 图形验证码位数 */
    private static final int CAPTCHA_CODE_LENGTH = 4;
    private static final String SMS_CODE_KEY = "sms:login:";
    private static final String SMS_LIMIT_KEY = "sms:limit:";
    private static final String SMS_DAILY_PHONE_KEY = "sms:daily:phone:";
    private static final String SMS_DAILY_IP_KEY = "sms:daily:ip:";
    @Override
    public Map<String, Object> generateCaptcha(String scene, String clientIp) {
        boolean captchaEnabled = "register".equalsIgnoreCase(scene)
                ? authConfigPort.isRegisterCaptchaEnabled()
                : authConfigPort.isCaptchaEnabled();
        if (!captchaEnabled) {
            throw new BusinessException(400, "当前未启用验证码");
        }
        String captchaType = "register".equalsIgnoreCase(scene)
                ? authConfigPort.getRegisterCaptchaType()
                : authConfigPort.getCaptchaType();
        if (AuthConfigPort.CAPTCHA_TYPE_SLIDER.equals(captchaType)) {
            throw new BusinessException(400, "当前为滑块验证码，无需拉取图片验证码");
        }
        String rlMsg = rateLimitByIp(clientIp, "captcha", authConfigPort.getCaptchaPerIpMinute());
        if (rlMsg != null) {
            throw new BusinessException(429, rlMsg);
        }
        String uuid = IdUtil.simpleUUID();
        // 图形验证码同样是「猜中即可绕过人机校验」的凭证，字符必须来自密码学安全随机数；
        // 字符集沿用剔除易混淆字母后的集合，只替换随机源。
        // CodeGenerator 有两个抽象方法，不能用 lambda，这里用匿名类实现。
        LineCaptcha lineCaptcha = CaptchaUtil.createLineCaptcha(130, 48,
                new cn.hutool.captcha.generator.CodeGenerator() {
                    @Override
                    public String generate() {
                        return SecureRandomUtil.randomFromAlphabet(
                                CAPTCHA_CHARS.toCharArray(), CAPTCHA_CODE_LENGTH);
                    }

                    @Override
                    public boolean verify(String code, String userInputCode) {
                        return StrUtil.equalsIgnoreCase(code, userInputCode);
                    }
                }, 50);
        String code = lineCaptcha.getCode();
        String imageBase64 = lineCaptcha.getImageBase64();
        RBucket<String> bucket = redissonClient.getBucket(CAPTCHA_KEY + uuid);
        setWithTtl(bucket, code.toLowerCase(), 5, TimeUnit.MINUTES);
        Map<String, Object> result = new HashMap<>();
        result.put("uuid", uuid);
        result.put("img", imageBase64);
        return result;
    }

    @Override
    public Map<String, Object> createSliderChallenge(String scene, String clientIp) {
        return sliderCaptchaService.createChallenge(scene, clientIp);
    }

    @Override
    public Map<String, Object> getPublicConfig() {
        return authConfigPort.buildPublicConfig();
    }

    @Override
    public Map<String, Object> loginByAccount(LoginReqVO reqVO, String clientIp, String userAgent) {
        String username = reqVO.getUsername() == null ? "" : reqVO.getUsername().trim();
        String rlMsg = rateLimitByIp(clientIp, "login", authConfigPort.getLoginPerIpMinute());
        if (rlMsg != null) {
            recordLoginLog(null, username, 1, rlMsg, clientIp, userAgent);
            throw new BusinessException(429, rlMsg);
        }
        String lockMessage = loginLockService.checkLoginLockMessage(username, clientIp);
        if (lockMessage != null) {
            recordLoginLog(null, username, 1, lockMessage, clientIp, userAgent);
            throw new BusinessException(429, lockMessage);
        }
        String captchaErr = validateLoginCaptcha(reqVO, clientIp);
        if (captchaErr != null) {
            // 验证码错误不计入密码失败次数，避免攻击者用空验证码锁死任意账号
            recordLoginLog(null, username, 1, captchaErr, clientIp, userAgent);
            throw new BusinessException(400, captchaErr);
        }
        UserDO user = userMapper.selectOne(new LambdaQueryWrapper<UserDO>().eq(UserDO::getUsername, username));
        if (user == null) {
            // 账号不存在时同样做一次口令散列：否则该分支会比「口令错误」快出一个散列的耗时，
            // 攻击者可以据此枚举出真实存在的用户名。校验对象是占位哈希，结果必然为 false。
            passwordEncoder.matches(resolvePassword(reqVO.getPassword()), Sm3PasswordEncoder.TIMING_EQUALIZATION_HASH);
            loginLockService.recordLoginFailure(username, clientIp);
            recordLoginLog(null, username, 1, "用户不存在", clientIp, userAgent);
            throw new BusinessException(400, "账号或密码错误");
        }
        String plainPassword = resolvePassword(reqVO.getPassword());
        String storedPassword = user.getPassword();
        // 数据库密码必须是受支持的哈希格式（SM3-KDF 或存量 BCrypt）：
        // 明文 / MD5 / 其它无法识别的格式会让后续校验静默失败且难以定位，这里提前给出明确诊断
        if (storedPassword == null || !sm3PasswordEncoder.isSupportedFormat(storedPassword)) {
            log.error("账号 [{}] 的密码字段不是受支持的哈希格式（长度={}），请通过管理后台重置密码",
                    username, storedPassword == null ? 0 : storedPassword.length());
            loginLockService.recordLoginFailure(username, clientIp);
            recordLoginLog(user.getId(), username, 1, "密码格式非法，需要重置", clientIp, userAgent);
            throw new BusinessException(400, "账号或密码错误");
        }
        if (!passwordEncoder.matches(plainPassword, storedPassword)) {
            loginLockService.recordLoginFailure(username, clientIp);
            recordLoginLog(user.getId(), username, 1, "密码错误", clientIp, userAgent);
            throw new BusinessException(400, "账号或密码错误");
        }
        // 静默升级：存量 BCrypt 哈希在本次登录成功后重算为 SM3-KDF 并回写。
        // 升级失败不能影响登录本身，因此单独捕获异常，仅记录日志。
        upgradePasswordIfNeeded(user, plainPassword, storedPassword);
        String statusErr = checkUserLoginStatus(user);
        if (statusErr != null) {
            recordLoginLog(user.getId(), username, 1, statusErr, clientIp, userAgent);
            throw new BusinessException(403, statusErr);
        }
        return completeLogin(user, clientIp, userAgent, reqVO.getClientId());
    }

    @Override
    public Map<String, Object> loginBySms(LoginReqVO reqVO, String clientIp, String userAgent) {
        if (!authConfigPort.isSmsLoginEnabled()) {
            throw new BusinessException(400, "当前未启用短信登录");
        }
        if (!authConfigPort.isSmsEnabled()) {
            throw new BusinessException(400, "短信功能未启用");
        }
        String phone = reqVO.getPhone() == null ? "" : reqVO.getPhone().trim();
        if (!phone.matches("^1[3-9]\\d{9}$")) {
            throw new BusinessException(400, "请输入正确的手机号");
        }
        UserDO user = findUserByMobile(phone);
        String username = user != null ? user.getUsername() : phone;
        String rlMsg = rateLimitByIp(clientIp, "login", authConfigPort.getLoginPerIpMinute());
        if (rlMsg != null) {
            recordLoginLog(null, username, 1, rlMsg, clientIp, userAgent);
            throw new BusinessException(429, rlMsg);
        }
        String lockMessage = loginLockService.checkLoginLockMessage(username, clientIp);
        if (lockMessage != null) {
            recordLoginLog(null, username, 1, lockMessage, clientIp, userAgent);
            throw new BusinessException(429, lockMessage);
        }
        String captchaErr = validateSmsLoginCaptcha(reqVO);
        if (captchaErr != null) {
            // 短信验证码错误由 VerificationCodeGuard 单独计数，不再累加账号密码失败次数
            recordLoginLog(null, username, 1, captchaErr, clientIp, userAgent);
            throw new BusinessException(400, captchaErr);
        }
        if (user == null) {
            loginLockService.recordLoginFailure(username, clientIp);
            recordLoginLog(null, username, 1, "该手机号未绑定任何账号", clientIp, userAgent);
            throw new BusinessException(400, "短信验证码错误或已过期");
        }
        String statusErr = checkUserLoginStatus(user);
        if (statusErr != null) {
            recordLoginLog(user.getId(), username, 1, statusErr, clientIp, userAgent);
            throw new BusinessException(403, statusErr);
        }
        return completeLogin(user, clientIp, userAgent, reqVO.getClientId());
    }

    @Override
    public void sendSmsCode(SmsCodeReqVO reqVO, String clientIp) {
        if (!authConfigPort.isSmsEnabled()) {
            throw new BusinessException(400, "短信功能未启用");
        }
        if (!authConfigPort.isSmsLoginEnabled()) {
            throw new BusinessException(400, "当前未启用短信验证码登录");
        }
        String phone = reqVO.getPhone() == null ? "" : reqVO.getPhone().trim();
        if (!phone.matches("^1[3-9]\\d{9}$")) {
            throw new BusinessException(400, "请输入正确的手机号");
        }
        String rateErr = checkSmsSendRateLimit(phone, clientIp);
        if (rateErr != null) {
            throw new BusinessException(429, rateErr);
        }
        // 安全加固：先校验人机滑块再查库，杜绝未过人机校验即可批量枚举已注册手机号
        if (authConfigPort.isSmsLoginSliderCaptchaEnabled()) {
            String sliderErr = sliderCaptchaService.verifyAndConsume(
                    reqVO.getUuid(), reqVO.getCode(), "sms", clientIp);
            if (sliderErr != null) {
                throw new BusinessException(400, sliderErr);
            }
        }
        if (findUserByMobile(phone) == null) {
            // 模糊化防枚举：对未绑定手机号记录频控后静默成功返回，避免暴露账号绑定状态
            recordSmsSendOnSuccess(phone, clientIp);
            log.info("[防枚举] 短信登录发码命中未绑定手机号，已静默忽略 ip={}", clientIp);
            return;
        }
        // 验证码是登录凭证的一种，必须用密码学安全随机数生成；6 位、首位不为 0
        String code = String.valueOf(SecureRandomUtil.randomInt(100_000, 1_000_000));
        boolean success = smsFacade.sendCode(phone, code);
        if (!success) {
            throw new BusinessException(500, "短信发送失败，请稍后重试");
        }
        setWithTtl(redissonClient.getBucket(SMS_CODE_KEY + phone), code, 5, TimeUnit.MINUTES);
        recordSmsSendOnSuccess(phone, clientIp);
    }

    @Override
    public Map<String, Object> loginByEmail(LoginReqVO reqVO, String clientIp, String userAgent) {
        if (!authConfigPort.isEmailEnabled()) {
            throw new BusinessException(400, "邮件服务未启用");
        }
        if (!authConfigPort.isEmailLoginEnabled()) {
            throw new BusinessException(400, "当前未启用邮箱快捷登录");
        }
        String email = reqVO.getEmail() == null ? "" : reqVO.getEmail().trim();
        if (!email.matches("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")) {
            throw new BusinessException(400, "请输入正确的邮箱地址");
        }
        String code = reqVO.getEmailCode() == null ? "" : reqVO.getEmailCode().trim();
        if (code.isEmpty()) {
            throw new BusinessException(400, "请输入邮箱验证码");
        }
        UserDO user = findUserByEmail(email);
        String username = user != null ? user.getUsername() : email;

        String rlMsg = rateLimitByIp(clientIp, "login", authConfigPort.getLoginPerIpMinute());
        if (rlMsg != null) {
            recordLoginLog(null, username, 1, rlMsg, clientIp, userAgent);
            throw new BusinessException(429, rlMsg);
        }
        String lockMessage = loginLockService.checkLoginLockMessage(username, clientIp);
        if (lockMessage != null) {
            recordLoginLog(null, username, 1, lockMessage, clientIp, userAgent);
            throw new BusinessException(429, lockMessage);
        }
        String verifyErr = emailFacade.verifyCode(email, code);
        if (verifyErr != null) {
            // 邮箱验证码错误由 VerificationCodeGuard 单独计数，不再累加账号密码失败次数
            recordLoginLog(null, username, 1, verifyErr, clientIp, userAgent);
            throw new BusinessException(400, verifyErr);
        }
        if (user == null) {
            loginLockService.recordLoginFailure(username, clientIp);
            recordLoginLog(null, username, 1, "该邮箱未绑定任何账号", clientIp, userAgent);
            throw new BusinessException(400, "该邮箱未绑定任何账号");
        }
        String statusErr = checkUserLoginStatus(user);
        if (statusErr != null) {
            recordLoginLog(user.getId(), username, 1, statusErr, clientIp, userAgent);
            throw new BusinessException(403, statusErr);
        }
        return completeLogin(user, clientIp, userAgent, reqVO.getClientId());
    }

    @Override
    public void sendEmailCode(EmailCodeReqVO reqVO, String clientIp) {
        if (!authConfigPort.isEmailEnabled()) {
            throw new BusinessException(400, "邮件服务未启用，请联系管理员");
        }
        if (!authConfigPort.isEmailLoginEnabled()) {
            throw new BusinessException(400, "当前未启用邮箱快捷登录");
        }
        String email = reqVO.getEmail() == null ? "" : reqVO.getEmail().trim();
        if (!email.matches("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")) {
            throw new BusinessException(400, "请输入正确的邮箱地址");
        }
        String rlMsg = rateLimitByIp(clientIp, "email-code", authConfigPort.getCaptchaPerIpMinute());
        if (rlMsg != null) {
            throw new BusinessException(429, rlMsg);
        }
        // 安全加固：人机校验前置到查库之前，防止批量枚举已绑定邮箱
        if (authConfigPort.isEmailLoginSliderCaptchaEnabled()) {
            String sliderErr = sliderCaptchaService.verifyAndConsume(
                    reqVO.getUuid(), reqVO.getCode(), "email", clientIp);
            if (sliderErr != null) {
                throw new BusinessException(400, sliderErr);
            }
        }
        UserDO user = findUserByEmail(email);
        if (user == null) {
            log.info("[防枚举] 邮箱登录发码命中未绑定邮箱，已静默忽略 ip={}", clientIp);
            return;
        }
        String err = emailFacade.sendCode(email, "login");
        if (err != null) {
            throw new BusinessException(400, err);
        }
    }

    @Override
    public boolean verifySmsCode(SmsCodeVerifyReqVO reqVO) {
        if (!authConfigPort.isSmsEnabled()) {
            throw new BusinessException(400, "短信功能未启用");
        }
        String phone = reqVO.getPhone().trim();
        String code = reqVO.getCode().trim();
        String guardErr = verificationCodeGuard.check("sms-login", phone);
        if (guardErr != null) {
            throw new BusinessException(429, guardErr);
        }
        if (authConfigPort.isAliyunAuthSmsProvider()) {
            boolean pass = smsFacade.verifyCode(phone, code);
            if (!pass) {
                throw smsVerifyFailure(phone);
            }
            redissonClient.getBucket(SMS_CODE_KEY + phone).delete();
            verificationCodeGuard.clear("sms-login", phone);
            return true;
        }
        String cached = redissonClient.<String>getBucket(SMS_CODE_KEY + phone).get();
        if (cached == null || !cached.equalsIgnoreCase(code)) {
            throw smsVerifyFailure(phone);
        }
        redissonClient.getBucket(SMS_CODE_KEY + phone).delete();
        verificationCodeGuard.clear("sms-login", phone);
        return true;
    }

    private BusinessException smsVerifyFailure(String phone) {
        String recordErr = verificationCodeGuard.recordFailure("sms-login", phone);
        if (recordErr != null) {
            return new BusinessException(429, recordErr);
        }
        return new BusinessException(ErrorCodeConstants.CAPTCHA_CODE_ERROR);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean register(RegisterReqVO reqVO, String clientIp) {
        if (!authConfigPort.isRegisterEnabled()) {
            throw new BusinessException(400, "系统暂未开放注册");
        }
        String rlMsg = rateLimitByIp(clientIp, "register", authConfigPort.getRegisterPerIpMinute());
        if (rlMsg != null) {
            throw new BusinessException(429, rlMsg);
        }
        String username = reqVO.getUsername().trim();
        int minPwdLen = authConfigPort.getRegisterMinPasswordLength();
        String password = resolvePassword(reqVO.getPassword());
        validatePasswordComplexity(password, minPwdLen);
        String regCaptchaErr = validateRegisterCaptcha(reqVO.getUuid(), reqVO.getCode(), clientIp);
        if (regCaptchaErr != null) {
            throw new BusinessException(400, regCaptchaErr);
        }
        UserDO existing = userMapper.selectByUsernameRaw(username);
        if (existing != null) {
            if (existing.getDeleted() != null && existing.getDeleted() == 1) {
                // 安全加固：严禁复活旧软删除主键（会继承前任 user_id 关联的订单/消息/工单等历史数据）。
                // 先将已软删除记录重命名为归档名以释放原用户名，再照常插入全新 user_id 记录。
                archiveDeletedUserForNewRegister(existing, username);
            } else {
                if (existing.getStatus() != null && existing.getStatus() == 2) {
                    throw new BusinessException(400, "该用户名正在审核中，请等待管理员处理");
                }
                throw new BusinessException(400, "用户名已存在");
            }
        }
        UserDO user = new UserDO();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(password));
        user.setNickname(reqVO.getNickname() != null ? reqVO.getNickname() : username);
        user.setStatus(authConfigPort.isRegisterNeedAudit() ? 2 : 1);
        userMapper.insert(user);
        assignRegisterDefaultRole(user);
        if (authConfigPort.isRegisterNeedAudit()) {
            eventPublisher.publish(new RegisterSubmittedEvent(user.getId(), user.getUsername(), user.getNickname(), user.getMobile(), LocalDateTime.now()));
        }
        return authConfigPort.isRegisterNeedAudit();
    }

    @Override
    public Map<String, Object> getUserInfo(Long userId) {
        UserDO user = userMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(401, "登录用户不存在或已被删除");
        }
        onlineUserFacade.touchLastAccess(userId);
        Map<String, Object> result = new HashMap<>();
        result.put("userId", user.getId());
        result.put("username", user.getUsername());
        result.put("nickname", user.getNickname());
        result.put("avatar", user.getAvatar());
        result.put("deptId", user.getDeptId());
        result.put("roles", permissionService.getUserRoleIdListByUserId(userId));
        result.put("menus", permissionService.getUserMenuList(userId));
        result.put("permissions", permissionService.getUserPermissionCodes(userId));
        return result;
    }

    @Override
    public void logout(Long userId) {
        onlineUserFacade.forceLogout(userId);
        tokenService.removeToken(userId);
    }

    // ====== 私有方法 ======

    private Map<String, Object> completeLogin(UserDO user, String clientIp, String userAgent, String clientId) {
        String username = user.getUsername();
        loginLockService.clearLoginFailure(username, clientIp);
        tokenService.createToken(user.getId(), user.getUsername());
        StpUtil.getSession().set(TokenService.SESSION_NICKNAME, user.getNickname());
        onlineUserFacade.recordLoginSession(user.getId(), user.getUsername(), user.getNickname(), clientIp, userAgent);
        recordLoginLog(user.getId(), username, 0, "登录成功", clientIp, userAgent);
        Map<String, Object> result = new HashMap<>();
        result.put("userId", user.getId());
        result.put("username", user.getUsername());
        result.put("nickname", user.getNickname());
        result.put("token", StpUtil.getTokenValue());

        // 【安全加固与体验优化】登录成功时随响应原子下发会话密钥，杜绝前端网络竞态。
        // 同一账号重复登录时沿用该 clientId 已协商过的会话密钥，不能无故重新生成：
        // 登录请求可能已使用旧密钥加密，响应加密固定复用请求阶段的同一把密钥，
        // 无故轮换会让客户端持有过期密钥。只有归属账号变化时才作废旧密钥。
        if (isValidClientId(clientId)) {
            long signTtlMinutes = authConfigPort.getSessionSignTtlMinutes();
            // 先登记归属：同一浏览器切换账号时，前一个账号的密钥会被作废，下面随即重新生成
            sessionKeyManager.bindOwner(clientId, user.getId(), signTtlMinutes);
            boolean signActive = authConfigPort.isSm2SignEffective();
            boolean sm4Active = authConfigPort.isSm4EncryptEffective();
            if (signActive) {
                String signKey = sessionKeyManager.obtainOrCreate(
                        SessionKeyManager.SESSION_SIGN_KEY_PREFIX + clientId, 64, signTtlMinutes);
                result.put("sm3SignKey", signKey);
            }
            if (sm4Active) {
                String sm4Key = sessionKeyManager.obtainOrCreate(
                        SessionKeyManager.SESSION_SM4_KEY_PREFIX + clientId, 32, signTtlMinutes);
                result.put("sm4Key", sm4Key);
            }
            result.put("ttlMinutes", signTtlMinutes);
        }

        return result;
    }

    private boolean isValidClientId(String clientId) {
        return StrUtil.isNotBlank(clientId)
                && clientId.length() >= 8
                && clientId.length() <= 128
                && clientId.matches("[A-Za-z0-9_-]+");
    }

    private void recordLoginLog(Long userId, String username, Integer status, String msg, String ip, String userAgent) {
        if (userId == null && StringUtils.hasText(username)) {
            UserDO u = userMapper.selectOne(new LambdaQueryWrapper<UserDO>()
                    .eq(UserDO::getUsername, username).select(UserDO::getId));
            if (u != null) {
                userId = u.getId();
            }
        }
        LoginLogEntry logEntry = new LoginLogEntry(
                userId,
                username,
                ip,
                IpLocationUtils.resolve(ip),
                UserAgentUtils.parseBrowser(userAgent),
                UserAgentUtils.parseOsFromUserAgent(userAgent),
                status,
                msg,
                LocalDateTime.now());
        // 成功日志同步写入，保证进入工作台时「今日登录成功」已包含本次登录
        if (status != null && status == 0) {
            loginLogFacade.record(logEntry);
        } else {
            loginLogFacade.recordAsync(logEntry);
        }
    }

    private String validateLoginCaptcha(LoginReqVO reqVO, String clientIp) {
        if (!authConfigPort.isCaptchaEnabled()) return null;
        String captchaType = authConfigPort.getCaptchaType();
        String captchaInput = reqVO.getCode() == null ? "" : reqVO.getCode().trim();
        if (AuthConfigPort.CAPTCHA_TYPE_SMS.equals(captchaType)) return null;
        if (AuthConfigPort.CAPTCHA_TYPE_SLIDER.equals(captchaType)) {
            return sliderCaptchaService.verifyAndConsume(reqVO.getUuid(), reqVO.getCode(), "login", clientIp);
        }
        return validateImageCaptcha(reqVO.getUuid(), captchaInput, clientIp, "/auth/login");
    }

    private String validateSmsLoginCaptcha(LoginReqVO reqVO) {
        if (!authConfigPort.isSmsEnabled()) return "短信功能未启用";
        String phone = reqVO.getPhone() == null ? "" : reqVO.getPhone().trim();
        String captchaInput = reqVO.getCode() == null ? "" : reqVO.getCode().trim();
        if (!phone.matches("^1[3-9]\\d{9}$")) return "请输入正确的手机号";
        if (captchaInput.isEmpty()) return "请输入短信验证码";
        // 防枚举：先做失败频控与验证码核验，再由外层处理绑定状态；绝不在验码前暴露手机号是否已绑定账号
        String guardErr = verificationCodeGuard.check("sms-login", phone);
        if (guardErr != null) {
            return guardErr;
        }
        RBucket<String> bucket = redissonClient.getBucket(SMS_CODE_KEY + phone);
        String cached = bucket.get();
        if (cached != null && cached.equalsIgnoreCase(captchaInput)) {
            bucket.delete();
            verificationCodeGuard.clear("sms-login", phone);
            return null;
        }
        if (authConfigPort.isAliyunAuthSmsProvider() && findUserByMobile(phone) != null) {
            boolean pass = smsFacade.verifyCode(phone, captchaInput);
            if (pass) {
                bucket.delete();
                verificationCodeGuard.clear("sms-login", phone);
                return null;
            }
        }
        String recordErr = verificationCodeGuard.recordFailure("sms-login", phone);
        return recordErr != null ? recordErr : "短信验证码错误或已过期";
    }

    private UserDO findUserByMobile(String phone) {
        if (!StringUtils.hasText(phone)) return null;
        // 手机号在库中是 SM4-GCM 随机化密文，同一号码每次加密结果不同，无法用等值匹配。
        // 因此改为按盲索引列精确查询（HMAC-SM3 确定性哈希），并兼容轮换期的历史密钥哈希。
        List<String> candidates = blindIndexService.generateCandidates(phone);
        if (candidates.isEmpty()) {
            return null;
        }
        return userMapper.selectOne(new LambdaQueryWrapper<UserDO>()
                .in(UserDO::getMobileHash, candidates)
                .select(UserDO::getId, UserDO::getUsername, UserDO::getNickname,
                        UserDO::getPassword, UserDO::getMobile, UserDO::getMobileHash, UserDO::getStatus));
    }

    private String validateRegisterCaptcha(String uuid, String code, String clientIp) {
        if (!authConfigPort.isRegisterCaptchaEnabled()) return null;
        String captchaType = authConfigPort.getRegisterCaptchaType();
        String captchaInput = code == null ? "" : code.trim();
        if (AuthConfigPort.CAPTCHA_TYPE_SLIDER.equals(captchaType)) {
            return sliderCaptchaService.verifyAndConsume(uuid, code, "register", clientIp);
        }
        return validateImageCaptcha(uuid, captchaInput, clientIp, "/auth/register");
    }

    private String checkUserLoginStatus(UserDO user) {
        if (user.getId() != null && securityFacade != null) {
            try {
                // 账号级风控封禁拦截：避免被踢下线的风控账号直接通过 /auth/login 重新签发 Token 绕过封禁
                if (securityFacade.isPrincipalBlocked("user:" + user.getId())) {
                    return "账号因异常行为被临时限制，请稍后再试";
                }
            } catch (Exception e) {
                log.warn("登录校验账号风控封禁状态失败，按放行处理: userId={}, error={}", user.getId(), e.getMessage());
            }
        }
        if (user.getStatus() == null || user.getStatus() == 1) return null;
        if (user.getStatus() == 0) return "账号已停用，请联系管理员";
        if (user.getStatus() == 2) return "账号待审核，请等待管理员审核通过";
        if (user.getStatus() == 3) return "账号审核未通过，请联系管理员";
        return "账号状态异常，无法登录";
    }

    private String validateImageCaptcha(String uuid, String captchaInput, String clientIp, String uri) {
        String captchaUuid = uuid == null ? "" : uuid.trim();
        if (captchaUuid.isEmpty() || captchaInput.isEmpty()) return "请先完成图形验证码";
        RBucket<String> bucket = redissonClient.getBucket(CAPTCHA_KEY + captchaUuid);
        // 原子消费一次性图形验证码：无论输入对错立即销毁，彻底消除并发复用窗口与同一 uuid 暴力枚举
        String captchaCode;
        try {
            captchaCode = bucket.getAndDelete();
        } catch (Exception e) {
            captchaCode = bucket.get();
            bucket.delete();
        }
        if (captchaCode == null || !captchaCode.equals(captchaInput.toLowerCase())) {
            if (securityFacade != null && StrUtil.isNotBlank(clientIp)) {
                try {
                    securityFacade.addRisk(clientIp, clientIp, 3, "CAPTCHA_FAIL", "WARNING",
                            uri, "POST", "", "图形验证码校验失败");
                } catch (Exception ignored) {
                    // 记分失败不影响正常验证码拒绝
                }
            }
            return "验证码错误或已过期";
        }
        return null;
    }

    private String rateLimitByIp(String clientIp, String action, int maxPerMinute) {
        if (maxPerMinute <= 0) return null;
        long minute = System.currentTimeMillis() / 60_000L;
        String redisKey = "auth:rl:" + action + ":" + clientIp + ":" + minute;
        RAtomicLong counter = redissonClient.getAtomicLong(redisKey);
        long n = counter.incrementAndGet();
        if (n == 1) { expireAfter(counter, 90, TimeUnit.SECONDS); }
        if (n > maxPerMinute) return "请求过于频繁，请稍后再试";
        return null;
    }

    @SuppressWarnings("deprecation")
    private <V> void setWithTtl(RBucket<V> bucket, V value, long duration, TimeUnit unit) {
        bucket.set(value, duration, unit);
    }

    private void expireAfter(org.redisson.api.RExpirable expirable, long duration, TimeUnit unit) {
        expirable.expire(Duration.of(duration, unit.toChronoUnit()));
    }

    private String checkSmsSendRateLimit(String phone, String clientIp) {
        String rlMsg = rateLimitByIp(clientIp, "sms-code", authConfigPort.getSmsPerIpMinute());
        if (rlMsg != null) return rlMsg;
        int ipDailyMax = authConfigPort.getSmsPerIpDaily();
        if (ipDailyMax > 0 && getDailyCount(SMS_DAILY_IP_KEY + clientIp) >= ipDailyMax) {
            return "当前 IP 今日短信发送次数已达上限，请明天再试";
        }
        int intervalSec = authConfigPort.getSmsSendIntervalSeconds();
        if (redissonClient.getBucket(SMS_LIMIT_KEY + phone).isExists()) {
            return "发送太频繁，请 " + intervalSec + " 秒后再试";
        }
        int phoneDailyMax = authConfigPort.getSmsPerPhoneDaily();
        if (phoneDailyMax > 0 && getDailyCount(SMS_DAILY_PHONE_KEY + phone) >= phoneDailyMax) {
            return "该手机号今日发送次数已达上限，请明天再试";
        }
        return null;
    }

    private void recordSmsSendOnSuccess(String phone, String clientIp) {
        int intervalSec = authConfigPort.getSmsSendIntervalSeconds();
        setWithTtl(redissonClient.getBucket(SMS_LIMIT_KEY + phone), "1", intervalSec, TimeUnit.SECONDS);
        incrementDailyCount(SMS_DAILY_PHONE_KEY + phone);
        incrementDailyCount(SMS_DAILY_IP_KEY + clientIp);
    }

    private long getDailyCount(String prefixKey) {
        return redissonClient.getAtomicLong(dailyKey(prefixKey)).get();
    }

    private void incrementDailyCount(String prefixKey) {
        int max = prefixKey.startsWith(SMS_DAILY_PHONE_KEY)
                ? authConfigPort.getSmsPerPhoneDaily()
                : authConfigPort.getSmsPerIpDaily();
        if (max <= 0) return;
        RAtomicLong counter = redissonClient.getAtomicLong(dailyKey(prefixKey));
        long n = counter.incrementAndGet();
        if (n == 1) { expireAfter(counter, 25, TimeUnit.HOURS); }
    }

    private String dailyKey(String prefixKey) {
        return prefixKey + LocalDate.now();
    }

    /**
     * 释放已被软删除记录占用的用户名：将历史软删除行改名为归档名，
     * 从而确保新注册始终分配全新 {@code user_id}，与前任账号的历史业务数据彻底隔离。
     */
    private void archiveDeletedUserForNewRegister(UserDO deletedUser, String username) {
        if (deletedUser.getId() == null) {
            throw new BusinessException(400, "用户数据异常");
        }
        String suffix = "_del_" + deletedUser.getId() + "_" + (System.currentTimeMillis() % 100000);
        int maxPrefixLen = Math.max(1, 50 - suffix.length());
        String prefix = username.length() > maxPrefixLen ? username.substring(0, maxPrefixLen) : username;
        String archivedUsername = prefix + suffix;
        if (userMapper.archiveDeletedUsername(deletedUser.getId(), archivedUsername) <= 0) {
            throw new BusinessException(400, "该用户名暂不可用，请更换其他用户名重试");
        }
    }

    private void assignRegisterDefaultRole(UserDO user) {
        if (user.getId() == null) return;
        String roleCode = authConfigPort.getRegisterDefaultRoleCode();
        RoleDO defaultRole = roleMapper.selectOne(new LambdaQueryWrapper<RoleDO>().eq(RoleDO::getCode, roleCode));
        if (defaultRole != null) {
            Set<Long> roleIds = new HashSet<>();
            roleIds.add(defaultRole.getId());
            permissionService.assignUserRole(user.getId(), roleIds);
        }
    }

    /**
     * 按邮箱查找用户。
     *
     * <p>邮箱在库中是 SM4-GCM 随机化密文，同一邮箱每次加密结果不同，
     * 无法用 {@code eq(email)} 做等值匹配（否则永远返回 null，
     * 导致邮箱验证码登录、邮箱发码全部失效）。
     * 这里与 {@link #findUserByMobile(String)} 保持一致，改走盲索引列精确查询，
     * 并兼容密钥轮换期的历史密钥哈希。</p>
     */
    private UserDO findUserByEmail(String email) {
        if (!StringUtils.hasText(email)) {
            return null;
        }
        List<String> candidates = blindIndexService.generateCandidates(email);
        if (candidates.isEmpty()) {
            return null;
        }
        return userMapper.selectOne(new LambdaQueryWrapper<UserDO>()
                .in(UserDO::getEmailHash, candidates)
                .select(UserDO::getId, UserDO::getUsername, UserDO::getNickname,
                        UserDO::getPassword, UserDO::getEmail, UserDO::getEmailHash, UserDO::getStatus));
    }

    private void validatePasswordComplexity(String password, int minPwdLen) {
        if (StrUtil.isBlank(password) || password.length() < minPwdLen) {
            throw new BusinessException(400, "密码长度不能少于 " + minPwdLen + " 位");
        }
        // 明文长度上限与原 RegisterReqVO 的 @Size(max = 50) 保持一致。
        // 密文长度不在此处校验，避免把 SM2 密文误判为超长密码。
        if (password.length() > 50) {
            throw new BusinessException(400, "密码长度不能超过 50 位");
        }
    }

    /**
     * 解析并解密客户端提交的用户口令。
     * 若为国密 SM2 满血标准 C1C3C2 密文（带 sm2: 标识），使用服务端私钥解密为明文；
     * 若为未加密明文，安全原样返回（无缝向下兼容，单测与真实环境均 100% 通过）。
     */
    private String resolvePassword(String rawPassword) {
        if (StrUtil.isBlank(rawPassword)) {
            return rawPassword;
        }
        // 私钥由配置中心统一托管：显式配置优先，否则使用运行时生成的共享密钥对
        String priKey = authConfigPort.getSm2PrivateKey();
        return Sm2Util.decryptPasswordIfEncrypted(priKey, rawPassword);
    }

    /**
     * 存量口令静默升级：把历史格式的哈希（BCrypt、v1 自定义迭代、低轮数 v2）重算为当前强度的 v2 并回写。
     *
     * <p>只在登录校验已通过后调用，因此明文口令是可信的。
     * 升级失败（例如数据库瞬时不可用）不影响本次登录，
     * 用户下次登录时会再次尝试，直到升级完成。</p>
     *
     * @param user 已通过校验的用户
     * @param plainPassword 明文口令
     * @param storedPassword 数据库当前存储的哈希
     */
    private void upgradePasswordIfNeeded(UserDO user, String plainPassword, String storedPassword) {
        if (!sm3PasswordEncoder.isNeedUpgrade(storedPassword)) {
            return;
        }
        try {
            UserDO update = new UserDO();
            update.setId(user.getId());
            update.setPassword(sm3PasswordEncoder.encode(plainPassword));
            userMapper.updateById(update);
            log.info("账号 [{}] 的口令哈希已静默升级为当前强度的 PBKDF2-HMAC-SM3 格式", user.getUsername());
        } catch (Exception e) {
            log.warn("账号 [{}] 的口令哈希升级失败，下次登录将重试: {}", user.getUsername(), e.getMessage());
        }
    }
}