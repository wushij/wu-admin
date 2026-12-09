package com.admin.server.platform.config.application;

import com.admin.server.platform.config.application.SystemConfigHelper;
import com.admin.server.platform.config.api.SecurityConfigPort;
import org.springframework.stereotype.Component;

/**
 * 安全风控配置端口实现：过渡期委托 config 的 {@link SystemConfigHelper}。
 */
@Component
public class SecurityConfigProvider implements SecurityConfigPort {

    private final SystemConfigHelper systemConfigHelper;

    public SecurityConfigProvider(SystemConfigHelper systemConfigHelper) {
        this.systemConfigHelper = systemConfigHelper;
    }

    @Override
    public boolean isRiskEnabled() {
        return systemConfigHelper.isRiskEnabled();
    }

    @Override
    public int getRiskWindowMinutes() {
        return systemConfigHelper.getRiskWindowMinutes();
    }

    @Override
    public int getRiskWarnScore() {
        return systemConfigHelper.getRiskWarnScore();
    }

    @Override
    public int getRiskNoticeScore() {
        return systemConfigHelper.getRiskNoticeScore();
    }

    @Override
    public int getRiskChallengeScore() {
        return systemConfigHelper.getRiskChallengeScore();
    }

    @Override
    public int getRiskBlockScore() {
        return systemConfigHelper.getRiskBlockScore();
    }

    @Override
    public int getRiskBanScore() {
        return systemConfigHelper.getRiskBanScore();
    }

    @Override
    public long getRiskBlockSeconds() {
        return systemConfigHelper.getRiskBlockSeconds();
    }

    @Override
    public long getRiskBanSeconds() {
        return systemConfigHelper.getRiskBanSeconds();
    }

    @Override
    public boolean isRiskChallengeEnabled() {
        return systemConfigHelper.isRiskChallengeEnabled();
    }

    @Override
    public String getRiskAlertWebhook() {
        return systemConfigHelper.getRiskAlertWebhook();
    }

    @Override
    public boolean isHoneypotEnabled() {
        return systemConfigHelper.isHoneypotEnabled();
    }

    @Override
    public int getHoneypotRiskDelta() {
        return systemConfigHelper.getHoneypotRiskDelta();
    }

    @Override
    public long getHoneypotBlockSeconds() {
        return systemConfigHelper.getHoneypotBlockSeconds();
    }

    @Override
    public int getHoneypotTarpitMs() {
        return systemConfigHelper.getHoneypotTarpitMs();
    }

    @Override
    public int getRiskPathScanThreshold() {
        return systemConfigHelper.getRiskPathScanThreshold();
    }

    @Override
    public String getRiskIpWhitelist() {
        return systemConfigHelper.getRiskIpWhitelist();
    }

    @Override
    public String getRiskCustomUaKeywords() {
        return systemConfigHelper.getRiskCustomUaKeywords();
    }
}
