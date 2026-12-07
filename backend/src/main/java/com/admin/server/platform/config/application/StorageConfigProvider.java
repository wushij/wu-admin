package com.admin.server.platform.config.application;

import com.admin.server.platform.config.application.SystemConfigHelper;
import com.admin.server.platform.config.api.StorageConfigPort;
import org.springframework.stereotype.Component;

/**
 * 文件存储配置端口实现：过渡期委托 config 的 {@link SystemConfigHelper}。
 */
@Component
public class StorageConfigProvider implements StorageConfigPort {

    private final SystemConfigHelper systemConfigHelper;

    public StorageConfigProvider(SystemConfigHelper systemConfigHelper) {
        this.systemConfigHelper = systemConfigHelper;
    }

    @Override
    public int getFileMaxSizeMb() {
        return systemConfigHelper.getFileMaxSizeMb();
    }

    @Override
    public String getFileAllowedExtensions() {
        return systemConfigHelper.getFileAllowedExtensions();
    }
}
