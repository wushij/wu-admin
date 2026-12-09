package com.admin.server.platform.iam.application.auth;
import lombok.RequiredArgsConstructor;

import cn.hutool.core.util.StrUtil;
import com.admin.server.framework.security.core.util.SecureRandomUtil;
import com.admin.server.platform.iam.infrastructure.persistence.po.UserDO;
import com.admin.server.platform.config.api.AuthConfigPort;
import com.admin.server.platform.messaging.api.SmsFacade;
import jakarta.annotation.Resource;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.util.concurrent.TimeUnit;

/**
 * 个人中心：短信验证重置密码（发码前强制滑块，不走系统配置开关）
 */
@Service
@RequiredArgsConstructor
public class ProfileSmsPasswordService {

    private static final String PROFILE_RESET_SMS_KEY = "sms:profile-reset:";
    private static final String SMS_LIMIT_KEY = "sms:limit:";
    private static final String SMS_DAILY_PHONE_KEY = "sms:daily:phone:";
    private static final String SMS_DAILY_IP_KEY = "sms:daily:ip:";

    private final AuthConfigPort authConfigPort;
    private final RedissonClient redissonClient;
    private final SmsFacade smsFacade;
    private final PasswordEncoder passwordEncoder;
    private final SliderCaptchaService sliderCaptchaService;
    private final com.admin.server.framework.security.core.service.VerificationCodeGuard verificationCodeGuard;

    public String sendResetCode(UserDO user, String clientIp, String sliderToken, String offsetXStr, String scene) {
        if (user == null || user.getId() == null) {
            return "用户不存在";
        }
        if (!authConfigPort.isSmsEnabled()) {
            return "短信功能未启用，请联系管理员";
        }
        String phone = normalizeMobile(user.getMobile());
        if (phone == null) {
            return "请先在基本资料中绑定手机号";
        }
        String sliderErr = sliderCaptchaService.verifyAndConsume(sliderToken, offsetXStr, scene, clientIp);
        if (sliderErr != null) {
            return sliderErr;
        }
        String rateErr = checkSmsSendRateLimit(phone, clientIp);
        if (rateErr != null) {
            return rateErr;
        }
        // 重置口令的验证码直接决定账号归属，必须用密码学安全随机数生成
        String code = String.valueOf(SecureRandomUtil.randomInt(100_000, 1_000_000));
        String template = authConfigPort.getSmsTemplateResetPassword();
        if (StrUtil.isBlank(template)) {
            template = authConfigPort.getSmsTemplateVerifyCode();
        }
        boolean success = StrUtil.isBlank(template)
                ? smsFacade.sendCode(phone, code)
                : smsFacade.sendCode(phone, code, template);
        if (!success) {
            return "短信发送失败，请稍后重试";
        }
        int expireMin = authConfigPort.getSmsCodeExpireMinutes();
        setWithTtl(redissonClient.getBucket(PROFILE_RESET_SMS_KEY + user.getId()), code, expireMin, TimeUnit.MINUTES);
        recordSmsSendOnSuccess(phone, clientIp);
        return null;
    }

    public String resetPasswordBySms(UserDO user, String smsCode, String newPassword, String confirmPassword) {
        if (user == null || user.getId() == null) {
            return "用户不存在";
        }
        if (!authConfigPort.isSmsEnabled()) {
            return "短信功能未启用，请联系管理员";
        }
        String phone = normalizeMobile(user.getMobile());
        if (phone == null) {
            return "请先在基本资料中绑定手机号";
        }
        String code = smsCode == null ? "" : smsCode.trim();
        if (code.isEmpty()) {
            return "请输入短信验证码";
        }
        // 口令可能是 SM2 密文：先解密再校验长度与一致性
        String plainPassword = authConfigPort.decryptPasswordIfEncrypted(newPassword);
        String plainConfirm = StrUtil.isBlank(confirmPassword)
                ? null
                : authConfigPort.decryptPasswordIfEncrypted(confirmPassword);
        if (StrUtil.isBlank(plainPassword)) {
            return "请输入新密码";
        }
        int minLen = authConfigPort.getRegisterMinPasswordLength();
        if (plainPassword.length() < minLen) {
            return "新密码长度不能少于 " + minLen + " 位";
        }
        if (plainConfirm != null && !plainPassword.equals(plainConfirm)) {
            return "两次输入的新密码不一致";
        }
        String verifyErr = verifySmsCode(user.getId(), phone, code);
        if (verifyErr != null) {
            return verifyErr;
        }
        user.setPassword(passwordEncoder.encode(plainPassword));
        return null;
    }

    private String verifySmsCode(Long userId, String phone, String code) {
        String subject = "user:" + userId;
        String guardErr = verificationCodeGuard.check("sms-reset", subject);
        if (guardErr != null) {
            return guardErr;
        }
        RBucket<String> bucket = redissonClient.getBucket(PROFILE_RESET_SMS_KEY + userId);
        String cached = bucket.get();
        if (cached != null && cached.equalsIgnoreCase(code)) {
            bucket.delete();
            verificationCodeGuard.clear("sms-reset", subject);
            return null;
        }
        if (authConfigPort.isAliyunAuthSmsProvider()) {
            boolean pass = smsFacade.verifyCode(phone, code);
            if (pass) {
                bucket.delete();
                verificationCodeGuard.clear("sms-reset", subject);
                return null;
            }
        }
        String recordErr = verificationCodeGuard.recordFailure("sms-reset", subject);
        return recordErr != null ? recordErr : "短信验证码不正确，请重新获取";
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

    private String checkSmsSendRateLimit(String phone, String clientIp) {
        String rlMsg = rateLimitByIp(clientIp, "profile-pwd-sms", authConfigPort.getSmsPerIpMinute());
        if (rlMsg != null) {
            return rlMsg;
        }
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

    private String rateLimitByIp(String clientIp, String action, int maxPerMinute) {
        if (maxPerMinute <= 0) {
            return null;
        }
        long minute = System.currentTimeMillis() / 60_000L;
        String redisKey = "auth:rl:" + action + ":" + clientIp + ":" + minute;
        RAtomicLong counter = redissonClient.getAtomicLong(redisKey);
        long n = counter.incrementAndGet();
        if (n == 1) {
            expireAfter(counter, 90, TimeUnit.SECONDS);
        }
        if (n > maxPerMinute) {
            return "请求过于频繁，请稍后再试";
        }
        return null;
    }

    private long getDailyCount(String prefixKey) {
        return redissonClient.getAtomicLong(dailyKey(prefixKey)).get();
    }

    private void incrementDailyCount(String prefixKey) {
        int max = prefixKey.startsWith(SMS_DAILY_PHONE_KEY)
                ? authConfigPort.getSmsPerPhoneDaily()
                : authConfigPort.getSmsPerIpDaily();
        if (max <= 0) {
            return;
        }
        RAtomicLong counter = redissonClient.getAtomicLong(dailyKey(prefixKey));
        long n = counter.incrementAndGet();
        if (n == 1) {
            expireAfter(counter, 25, TimeUnit.HOURS);
        }
    }

    private String dailyKey(String prefixKey) {
        return prefixKey + LocalDate.now();
    }

    @SuppressWarnings("deprecation")
    private <V> void setWithTtl(RBucket<V> bucket, V value, long duration, TimeUnit unit) {
        bucket.set(value, duration, unit);
    }

    private void expireAfter(org.redisson.api.RExpirable expirable, long duration, TimeUnit unit) {
        expirable.expire(Duration.of(duration, unit.toChronoUnit()));
    }
}
