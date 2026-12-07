package com.admin.server.platform.config.api;

/**
 * 文件存储配置端口（消费方定义，config 实现）。
 */
public interface StorageConfigPort {

    /** 平台允许的单文件上限（MB） */
    int PLATFORM_MAX_FILE_MB = 500;

    int getFileMaxSizeMb();

    String getFileAllowedExtensions();
}
