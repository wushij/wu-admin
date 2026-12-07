package com.admin.server.platform.messaging.api;

/**
 * 邮件契约（供兄弟上下文调用）。
 *
 * <p>验证码的生成、频控、日志与投递全部封装在 messaging 内部；
 * 调用方只关心「是否发送成功」与「校验是否通过」。</p>
 */
public interface EmailFacade {

    /**
     * 发送邮箱验证码。
     *
     * @param scene 业务场景：register / login / bind / resetPwd
     * @return {@code null} 表示已受理，非空字符串为面向用户的错误提示
     */
    String sendCode(String email, String scene);

    /**
     * 发送测试邮件（同步发送，便于返回错误提示）。
     *
     * @return {@code null} 表示成功，非空为错误提示
     */
    String sendTest(String email);

    /**
     * 校验邮箱验证码，校验通过后验证码立即失效。
     *
     * @return {@code null} 表示通过，非空为错误提示
     */
    String verifyCode(String email, String code);
}
