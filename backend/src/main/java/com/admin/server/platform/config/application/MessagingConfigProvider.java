package com.admin.server.platform.config.application;

import com.admin.server.platform.config.application.SystemConfigHelper;
import com.admin.server.platform.config.api.MessagingConfigPort;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Component;

/**
 * 消息渠道配置端口实现：过渡期委托 config 的 {@link SystemConfigHelper}。
 */
@Component
public class MessagingConfigProvider implements MessagingConfigPort {

    private final SystemConfigHelper systemConfigHelper;

    public MessagingConfigProvider(SystemConfigHelper systemConfigHelper) {
        this.systemConfigHelper = systemConfigHelper;
    }

    @Override
    public boolean isEmailEnabled() {
        return systemConfigHelper.isEmailEnabled();
    }

    @Override
    public String getEmailProvider() {
        return systemConfigHelper.getEmailProvider();
    }

    @Override
    public String getEmailUsername() {
        return systemConfigHelper.getEmailUsername();
    }

    @Override
    public String getEmailFromName() {
        return systemConfigHelper.getEmailFromName();
    }

    @Override
    public int getEmailCodeExpireMinutes() {
        return systemConfigHelper.getEmailCodeExpireMinutes();
    }

    @Override
    public int getEmailCodeLength() {
        return systemConfigHelper.getEmailCodeLength();
    }

    @Override
    public int getEmailDailyLimitPerEmail() {
        return systemConfigHelper.getEmailDailyLimitPerEmail();
    }

    @Override
    public int getEmailSendIntervalSeconds() {
        return systemConfigHelper.getEmailSendIntervalSeconds();
    }

    @Override
    public String getPlatformName() {
        return systemConfigHelper.getPlatformName();
    }

    @Override
    public JavaMailSenderImpl buildDynamicMailSender() {
        return systemConfigHelper.buildDynamicMailSender();
    }

    @Override
    public String getSmsAccessKeyId() {
        return systemConfigHelper.getSmsAccessKeyId();
    }

    @Override
    public String getSmsAccessKeySecret() {
        return systemConfigHelper.getSmsAccessKeySecret();
    }

    @Override
    public String getSmsProvider() {
        return systemConfigHelper.getSmsProvider();
    }

    @Override
    public String getSmsSignName() {
        return systemConfigHelper.getSmsSignName();
    }

    @Override
    public String getSmsTencentAppId() {
        return systemConfigHelper.getSmsTencentAppId();
    }

    @Override
    public String getSmsTemplateNotice() {
        return systemConfigHelper.getSmsTemplateNotice();
    }

    @Override
    public String getSmsTemplateVerifyCode() {
        return systemConfigHelper.getSmsTemplateVerifyCode();
    }

    @Override
    public String getSmsSchemeName() {
        return systemConfigHelper.getSmsSchemeName();
    }

    @Override
    public int getSmsCodeExpireMinutes() {
        return systemConfigHelper.getSmsCodeExpireMinutes();
    }
}
