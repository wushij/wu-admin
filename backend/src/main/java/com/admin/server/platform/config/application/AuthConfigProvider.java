package com.admin.server.platform.config.application;

import com.admin.server.platform.config.application.SystemConfigHelper;
import com.admin.server.platform.config.api.AuthConfigPort;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 认证配置端口实现：过渡期委托 config 的 {@link SystemConfigHelper}。
 */
@Component
public class AuthConfigProvider implements AuthConfigPort {

    private final SystemConfigHelper systemConfigHelper;

    public AuthConfigProvider(SystemConfigHelper systemConfigHelper) {
        this.systemConfigHelper = systemConfigHelper;
    }

    @Override
    public Map<String, Object> buildPublicConfig() {
        return systemConfigHelper.buildPublicConfig();
    }

    @Override
    public String decryptPasswordIfEncrypted(String rawPassword) {
        return systemConfigHelper.decryptPasswordIfEncrypted(rawPassword);
    }

    @Override
    public boolean isCaptchaEnabled() {
        return systemConfigHelper.isCaptchaEnabled();
    }

    @Override
    public String getCaptchaType() {
        return systemConfigHelper.getCaptchaType();
    }

    @Override
    public int getCaptchaPerIpMinute() {
        return systemConfigHelper.getCaptchaPerIpMinute();
    }

    @Override
    public int getLoginPerIpMinute() {
        return systemConfigHelper.getLoginPerIpMinute();
    }

    @Override
    public boolean isSmsLoginEnabled() {
        return systemConfigHelper.isSmsLoginEnabled();
    }

    @Override
    public boolean isSmsLoginSliderCaptchaEnabled() {
        return systemConfigHelper.isSmsLoginSliderCaptchaEnabled();
    }

    @Override
    public boolean isEmailLoginEnabled() {
        return systemConfigHelper.isEmailLoginEnabled();
    }

    @Override
    public boolean isEmailLoginSliderCaptchaEnabled() {
        return systemConfigHelper.isEmailLoginSliderCaptchaEnabled();
    }

    @Override
    public int getMaxRetryCount() {
        return systemConfigHelper.getMaxRetryCount();
    }

    @Override
    public int getMaxRetryCountIp() {
        return systemConfigHelper.getMaxRetryCountIp();
    }

    @Override
    public int getLockTimeMinutes() {
        return systemConfigHelper.getLockTimeMinutes();
    }

    @Override
    public boolean isRegisterEnabled() {
        return systemConfigHelper.isRegisterEnabled();
    }

    @Override
    public boolean isRegisterNeedAudit() {
        return systemConfigHelper.isRegisterNeedAudit();
    }

    @Override
    public boolean isRegisterCaptchaEnabled() {
        return systemConfigHelper.isRegisterCaptchaEnabled();
    }

    @Override
    public String getRegisterCaptchaType() {
        return systemConfigHelper.getRegisterCaptchaType();
    }

    @Override
    public String getRegisterDefaultRoleCode() {
        return systemConfigHelper.getRegisterDefaultRoleCode();
    }

    @Override
    public int getRegisterMinPasswordLength() {
        return systemConfigHelper.getRegisterMinPasswordLength();
    }

    @Override
    public int getRegisterPerIpMinute() {
        return systemConfigHelper.getRegisterPerIpMinute();
    }

    @Override
    public boolean isSmsEnabled() {
        return systemConfigHelper.isSmsEnabled();
    }

    @Override
    public boolean isAliyunAuthSmsProvider() {
        return systemConfigHelper.isAliyunAuthSmsProvider();
    }

    @Override
    public int getSmsSendIntervalSeconds() {
        return systemConfigHelper.getSmsSendIntervalSeconds();
    }

    @Override
    public int getSmsPerPhoneDaily() {
        return systemConfigHelper.getSmsPerPhoneDaily();
    }

    @Override
    public int getSmsPerIpMinute() {
        return systemConfigHelper.getSmsPerIpMinute();
    }

    @Override
    public int getSmsPerIpDaily() {
        return systemConfigHelper.getSmsPerIpDaily();
    }

    @Override
    public int getSmsCodeExpireMinutes() {
        return systemConfigHelper.getSmsCodeExpireMinutes();
    }

    @Override
    public String getSmsTemplateVerifyCode() {
        return systemConfigHelper.getSmsTemplateVerifyCode();
    }

    @Override
    public String getSmsTemplateResetPassword() {
        return systemConfigHelper.getSmsTemplateResetPassword();
    }

    @Override
    public String getSmsTemplateModifyPhone() {
        return systemConfigHelper.getSmsTemplateModifyPhone();
    }

    @Override
    public String getSmsTemplateBindPhone() {
        return systemConfigHelper.getSmsTemplateBindPhone();
    }

    @Override
    public boolean isEmailEnabled() {
        return systemConfigHelper.isEmailEnabled();
    }

    @Override
    public int getSessionSignExpireHours() {
        return systemConfigHelper.getSessionSignExpireHours();
    }

    @Override
    public long getSessionSignTtlMinutes() {
        return systemConfigHelper.getSessionSignTtlMinutes();
    }

    @Override
    public boolean isSm4EncryptEffective() {
        return systemConfigHelper.isSm4EncryptEffective();
    }

    @Override
    public boolean isSm2SignEffective() {
        return systemConfigHelper.isSm2SignEffective();
    }

    @Override
    public String getSm2PrivateKey() {
        return systemConfigHelper.getSm2PrivateKey();
    }
}
