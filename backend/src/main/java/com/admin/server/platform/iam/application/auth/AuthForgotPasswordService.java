package com.admin.server.platform.iam.application.auth;
import lombok.RequiredArgsConstructor;

import cn.hutool.core.util.StrUtil;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.admin.server.platform.iam.infrastructure.persistence.mapper.UserMapper;
import com.admin.server.platform.config.api.AuthConfigPort;
import com.admin.server.platform.security.api.SecurityFacade;
import jakarta.annotation.Resource;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RSet;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;

@Service
public class AuthForgotPasswordService {

    /** 同一 IP 在 5 分钟内探测不同找回密码用户名的数量上限，超限即触发防枚举拦截与风控记分 */
    private static final int MAX_PROBE_USERNAMES_PER_WINDOW = 5;
    private static final String FORGOT_PROBE_SET_PREFIX = "auth:rl:forgot-probe:";

    private final UserMapper userMapper;
    private final AuthConfigPort authConfigPort;
    private final ProfileSmsPasswordService profileSmsPasswordService;
    private final RedissonClient redissonClient;
    private final SecurityFacade securityFacade;

    @Autowired
    public AuthForgotPasswordService(UserMapper userMapper,
                                     AuthConfigPort authConfigPort,
                                     ProfileSmsPasswordService profileSmsPasswordService,
                                     RedissonClient redissonClient,
                                     ObjectProvider<SecurityFacade> securityFacadeProvider) {
        this.userMapper = userMapper;
        this.authConfigPort = authConfigPort;
        this.profileSmsPasswordService = profileSmsPasswordService;
        this.redissonClient = redissonClient;
        this.securityFacade = securityFacadeProvider != null ? securityFacadeProvider.getIfAvailable() : null;
    }

    /** 兼容 4 参构造器 */
    public AuthForgotPasswordService(UserMapper userMapper,
                                     AuthConfigPort authConfigPort,
                                     ProfileSmsPasswordService profileSmsPasswordService,
                                     RedissonClient redissonClient) {
        this(userMapper, authConfigPort, profileSmsPasswordService, redissonClient, null);
    }

    public UserDO resolveUser(String username) {
        if (StrUtil.isBlank(username)) {
            return null;
        }
        // 找回密码发生在登录前的公共端点，按用户名定位用户
        return userMapper.selectByUsernameRaw(username.trim());
    }

    public String validateUserForForgot(UserDO user) {
        if (!authConfigPort.isSmsEnabled()) {
            return "短信功能未启用，请联系管理员";
        }
        if (user == null || (user.getDeleted() != null && user.getDeleted() == 1)) {
            return "该账号不存在，请检查用户名";
        }
        if ("zhangsan".equalsIgnoreCase(user.getUsername())) {
            return "演示体验账号禁止找回密码";
        }
        String statusErr = checkUserStatus(user);
        if (statusErr != null) {
            return statusErr;
        }
        if (normalizeMobile(user.getMobile()) == null) {
            return "该账号未绑定手机号，请联系管理员重置密码";
        }
        return null;
    }

    public String maskMobile(String mobile) {
        String phone = normalizeMobile(mobile);
        if (phone == null) {
            return "";
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }

    public String sendResetCode(UserDO user, String clientIp, String sliderToken, String offsetXStr) {
        return profileSmsPasswordService.sendResetCode(user, clientIp, sliderToken, offsetXStr, "forgot");
    }

    public String resetPasswordBySms(UserDO user, String smsCode, String newPassword, String confirmPassword) {
        return profileSmsPasswordService.resetPasswordBySms(user, smsCode, newPassword, confirmPassword);
    }

    /**
     * 短信重置密码并持久化：内部先校验+改密（仅改内存），成功后再 updateById 落库，
     * 保证校验失败不会误持久化。事务覆盖落库阶段。
     */
    @Transactional(rollbackFor = Exception.class)
    public String resetPasswordAndSave(UserDO user, String smsCode, String newPassword, String confirmPassword) {
        String err = resetPasswordBySms(user, smsCode, newPassword, confirmPassword);
        if (err != null) {
            return err;
        }
        // 落库更新密码
        userMapper.updateById(user);
        return null;
    }

    public String rateLimitCheck(String clientIp) {
        return rateLimitByIp(clientIp, "forgot-pwd-check", authConfigPort.getSmsPerIpMinute());
    }

    /**
     * 找回密码用户名防枚举检查：统计同一 IP 5 分钟内查询的不重复用户名数量，
     * 超出上限时拦截并向风控记分（不泄露账号是否存在）。
     */
    public String checkAntiEnumProbe(String clientIp, String username) {
        if (StrUtil.isBlank(clientIp) || StrUtil.isBlank(username)) {
            return null;
        }
        try {
            String key = FORGOT_PROBE_SET_PREFIX + clientIp.trim();
            RSet<String> probeSet = redissonClient.getSet(key);
            if (probeSet == null) {
                return null;
            }
            String cleanUser = username.trim().toLowerCase(java.util.Locale.ROOT);
            probeSet.add(cleanUser);
            if (probeSet.size() == 1) {
                probeSet.expire(Duration.ofMinutes(5));
            }
            if (probeSet.size() >= MAX_PROBE_USERNAMES_PER_WINDOW) {
                if (securityFacade != null) {
                    securityFacade.addRisk("ip:" + clientIp.trim(), clientIp.trim(), 20,
                            "CODE_BRUTE_FORCE", "BLOCKED", "/auth/forgot-password/check", "POST", "",
                            "找回密码接口高频枚举不同用户名（5 分钟内 " + probeSet.size() + " 个）");
                }
                return "查询过于频繁，请 5 分钟后再试";
            }
        } catch (Exception ignored) {
            // Redis 故障不影响正常找回密码校验
        }
        return null;
    }

    private String checkUserStatus(UserDO user) {
        if (user.getStatus() == null || user.getStatus() == 1) {
            return null;
        }
        if (user.getStatus() == 0) {
            return "账号已停用，请联系管理员";
        }
        if (user.getStatus() == 2) {
            return "账号待审核，请等待管理员审核通过";
        }
        if (user.getStatus() == 3) {
            return "账号审核未通过，请联系管理员";
        }
        return "账号状态异常，请联系管理员";
    }

    private String normalizeMobile(String mobile) {
        if (mobile == null) {
            return null;
        }
        String phone = mobile.trim();
        if (!phone.matches("^1[3-9]\\d{9}$")) {
            return null;
        }
        return phone;
    }

    private String rateLimitByIp(String clientIp, String action, int maxPerMinute) {
        if (maxPerMinute <= 0) {
            return null;
        }
        long minute = System.currentTimeMillis() / 60_000L;
        String redisKey = "auth:rl:" + action + ":" + clientIp + ":" + minute;
        RAtomicLong counter = redissonClient.getAtomicLong(redisKey);
        long n = counter.incrementAndGet();
        if (n == 1) {
            counter.expire(Duration.ofSeconds(90));
        }
        if (n > maxPerMinute) {
            return "请求过于频繁，请稍后再试";
        }
        return null;
    }
}
