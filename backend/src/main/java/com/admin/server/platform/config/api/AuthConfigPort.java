package com.admin.server.platform.config.api;

import java.util.Map;

/**
 * 认证与注册配置端口（消费方定义，config 实现）。
 */
public interface AuthConfigPort {

    String CAPTCHA_TYPE_SLIDER = "slider";
    String CAPTCHA_TYPE_SMS = "sms";
    String LOGIN_TYPE_SMS = "sms";
    String LOGIN_TYPE_EMAIL = "email";

    Map<String, Object> buildPublicConfig();

    String decryptPasswordIfEncrypted(String rawPassword);

    // ===== 验证码与登录频控 =====

    boolean isCaptchaEnabled();

    String getCaptchaType();

    int getCaptchaPerIpMinute();

    int getLoginPerIpMinute();

    boolean isSmsLoginEnabled();

    boolean isSmsLoginSliderCaptchaEnabled();

    boolean isEmailLoginEnabled();

    boolean isEmailLoginSliderCaptchaEnabled();

    int getMaxRetryCount();

    int getMaxRetryCountIp();

    int getLockTimeMinutes();

    // ===== 注册 =====

    boolean isRegisterEnabled();

    boolean isRegisterNeedAudit();

    boolean isRegisterCaptchaEnabled();

    String getRegisterCaptchaType();

    String getRegisterDefaultRoleCode();

    int getRegisterMinPasswordLength();

    int getRegisterPerIpMinute();

    // ===== 短信 =====

    boolean isSmsEnabled();

    boolean isAliyunAuthSmsProvider();

    int getSmsSendIntervalSeconds();

    int getSmsPerPhoneDaily();

    int getSmsPerIpMinute();

    int getSmsPerIpDaily();

    int getSmsCodeExpireMinutes();

    String getSmsTemplateVerifyCode();

    String getSmsTemplateResetPassword();

    String getSmsTemplateModifyPhone();

    String getSmsTemplateBindPhone();

    // ===== 邮件 =====

    boolean isEmailEnabled();

    // ===== 会话签名 =====

    int getSessionSignExpireHours();

    long getSessionSignTtlMinutes();

    // ===== 国密能力开关 =====

    boolean isSm4EncryptEffective();

    boolean isSm2SignEffective();

    String getSm2PrivateKey();
}
