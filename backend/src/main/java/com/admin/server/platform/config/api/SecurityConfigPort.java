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

    /** 404 路径扫描探测阈值（默认 15） */
    default int getRiskPathScanThreshold() {
        return 15;
    }

    /** 风控 IP/CIDR 白名单（逗号或换行分隔） */
    default String getRiskIpWhitelist() {
        return "";
    }

    /** 自定义拦截 UA 关键字（逗号或换行分隔） */
    default String getRiskCustomUaKeywords() {
        return "";
    }
}
