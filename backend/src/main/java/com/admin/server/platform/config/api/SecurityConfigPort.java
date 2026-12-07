package com.admin.server.platform.config.api;

/**
 * 安全风控配置端口（消费方定义，config 实现）。
 */
public interface SecurityConfigPort {

    boolean isRiskEnabled();

    int getRiskWindowMinutes();

    int getRiskWarnScore();

    int getRiskNoticeScore();

    int getRiskChallengeScore();

    int getRiskBlockScore();

    int getRiskBanScore();

    long getRiskBlockSeconds();

    long getRiskBanSeconds();

    boolean isRiskChallengeEnabled();

    String getRiskAlertWebhook();

    boolean isHoneypotEnabled();

    int getHoneypotRiskDelta();

    long getHoneypotBlockSeconds();

    int getHoneypotTarpitMs();
}
