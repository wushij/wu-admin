package com.admin.server.platform.messaging.api;

/**
 * 短信契约（供兄弟上下文调用）。
 *
 * <p>业务与平台包发短信只依赖本接口，不接触 {@code SmsServiceFactory}、
 * 厂商 SDK 或短信日志表。厂商实现可在 {@code infrastructure/sms} 内替换。</p>
 */
public interface SmsFacade {

    /**
     * 发送验证码短信（使用默认模板）。
     *
     * @return true 表示已提交服务商成功，false 表示发送失败
     */
    boolean sendCode(String phone, String code);

    /**
     * 指定模板发送验证码（配置中心连通性测试等场景）。
     */
    boolean sendCode(String phone, String code, String templateCode);

    /**
     * 发送通知类短信。
     */
    boolean sendNotice(String phone, String title, String content);

    /**
     * 向支持云端核验的短信渠道（如阿里云短信认证）校验用户输入的验证码。
     */
    boolean verifyCode(String phone, String verifyCode);

    /**
     * 当前启用的服务商名称，供配置页展示。
     */
    String providerName();
}
