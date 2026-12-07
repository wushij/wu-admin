package com.admin.server.platform.config.api;

import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * 消息渠道配置端口（消费方定义，config 实现）。
 *
 * <p>messaging 只声明自己需要的配置项，不直接注入 952 行的
 * {@code SystemConfigHelper}；后续配置项拆分时只需调整实现类。</p>
 */
public interface MessagingConfigPort {

    boolean isEmailEnabled();

    String getEmailProvider();

    String getEmailUsername();

    String getEmailFromName();

    int getEmailCodeExpireMinutes();

    int getEmailCodeLength();

    int getEmailDailyLimitPerEmail();

    int getEmailSendIntervalSeconds();

    String getPlatformName();

    JavaMailSenderImpl buildDynamicMailSender();

    // ===== 短信服务商凭证（Dypns 客户端工厂用） =====

    String getSmsAccessKeyId();

    String getSmsAccessKeySecret();

    // ===== 短信渠道与模板 =====

    String getSmsProvider();

    String getSmsSignName();

    String getSmsTencentAppId();

    String getSmsTemplateNotice();

    String getSmsTemplateVerifyCode();

    String getSmsSchemeName();

    int getSmsCodeExpireMinutes();
}
