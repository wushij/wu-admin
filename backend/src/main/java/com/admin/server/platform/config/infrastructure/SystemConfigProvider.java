package com.admin.server.platform.config.infrastructure;
import lombok.RequiredArgsConstructor;

import com.admin.server.framework.config.DynamicConfigProvider;
import com.admin.server.framework.storage.StorageConfig;
import com.admin.server.platform.config.application.SystemConfigHelper;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;

@Component("dynamicConfigProvider")
@RequiredArgsConstructor
public class SystemConfigProvider implements DynamicConfigProvider {

    private final SystemConfigHelper systemConfigHelper;

    @Override
    public long getTokenExpirationMs() {
        return systemConfigHelper.getTokenExpirationMs();
    }

    @Override
    public boolean isConcurrentLogin() {
        return systemConfigHelper.isConcurrentLogin();
    }

    @Override
    public int getFileMaxSizeMb() {
        return systemConfigHelper.getFileMaxSizeMb();
    }

    @Override
    public String getFileAllowedExtensions() {
        return systemConfigHelper.getFileAllowedExtensions();
    }

    @Override
    public StorageConfig getStorageConfig() {
        return systemConfigHelper.getStorageConfig();
    }

    @Override
    public int getAuthPerIpMinute() {
        return systemConfigHelper.getAuthPerIpMinute();
    }

    @Override
    public int getFilesPerIpMinute() {
        return systemConfigHelper.getFilesPerIpMinute();
    }

    @Override
    public int getApiPerIpMinute() {
        return systemConfigHelper.getApiPerIpMinute();
    }

    @Override
    public boolean isTimestampEnabled() {
        return systemConfigHelper.isTimestampEnabled();
    }

    @Override
    public boolean isNonceEnabled() {
        return systemConfigHelper.isNonceEnabled();
    }

    @Override
    public boolean isSm2SignEffective() {
        return systemConfigHelper.isSm2SignEffective();
    }

    @Override
    public boolean isSm4EncryptEffective() {
        return systemConfigHelper.isSm4EncryptEffective();
    }

    @Override
    public boolean isSm2EnvelopeEnabled() {
        return systemConfigHelper.isSm2EnvelopeEnabled();
    }

    @Override
    public String getSm3SignKey() {
        return systemConfigHelper.getSm3SignKey();
    }

    @Override
    public String getSm4SecretKey() {
        return systemConfigHelper.getSm4SecretKey();
    }

    @Override
    public boolean isRiskEnabled() {
        return systemConfigHelper.isRiskEnabled();
    }

    @Override
    public boolean isRiskBehaviorEnabled() {
        return systemConfigHelper.isRiskBehaviorEnabled();
    }

    @Override
    public int getRiskExportThreshold() {
        return systemConfigHelper.getRiskExportThreshold();
    }

    @Override
    public int getRiskPageScanThreshold() {
        return systemConfigHelper.getRiskPageScanThreshold();
    }

    @Override
    public boolean isRiskChallengeEnabled() {
        return systemConfigHelper.isRiskChallengeEnabled();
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

    @Override
    public boolean isHoneypotEnabled() {
        return systemConfigHelper.isHoneypotEnabled();
    }
}
