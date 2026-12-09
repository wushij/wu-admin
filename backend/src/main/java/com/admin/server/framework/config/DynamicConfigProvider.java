package com.admin.server.framework.config;

import com.admin.server.framework.storage.StorageConfig;

/**
 * 动态运行时配置（由业务模块实现，framework 仅依赖此接口）
 */
public interface DynamicConfigProvider {

    long getTokenExpirationMs();

    /** Sa-Token is-concurrent：true 允许多端同时在线，false 新登录踢掉旧会话 */
    boolean isConcurrentLogin();

    int getFileMaxSizeMb();

    String getFileAllowedExtensions();

    /** 存储引擎配置 */
    StorageConfig getStorageConfig();

    /** 频率限制配置 */
    int getAuthPerIpMinute();
    int getFilesPerIpMinute();
    int getApiPerIpMinute();

    /** 接口安全与国密签名加密配置 */
    boolean isTimestampEnabled();
    boolean isNonceEnabled();
    boolean isSm2SignEffective();
    boolean isSm4EncryptEffective();

    /**
     * SM2 数字信封（模式 B）是否生效。
     *
     * <p>关闭后过滤器会拒绝 {@code X-Encrypted-Payload: SM2-SM4-GCM} 的请求，
     * 客户端收到 403 后回退到会话密钥模式（模式 A）。用于兼容性问题时的紧急降级。</p>
     */
    boolean isSm2EnvelopeEnabled();

    String getSm3SignKey();
    String getSm4SecretKey();

    /** 风控门禁配置 */
    boolean isRiskEnabled();
    boolean isRiskBehaviorEnabled();
    int getRiskExportThreshold();
    int getRiskPageScanThreshold();
    boolean isRiskChallengeEnabled();

    /** 404 路径扫描探测阈值：60 秒内不同 404 路径数达到该值判定为目录/漏洞扫描，默认 15 */
    default int getRiskPathScanThreshold() {
        return 15;
    }

    /** 风控 IP/CIDR 白名单（逗号或换行分隔），命中后免自动拦截与封禁 */
    default String getRiskIpWhitelist() {
        return "";
    }

    /** 自定义拦截 UA 关键字（逗号或换行分隔），叠加在内置爬虫特征库之上 */
    default String getRiskCustomUaKeywords() {
        return "";
    }

    /** 是否启用蜜罐诱捕（开启时仅将诱饵路径直放给蜜罐控制器记录） */
    default boolean isHoneypotEnabled() {
        return false;
    }
}
