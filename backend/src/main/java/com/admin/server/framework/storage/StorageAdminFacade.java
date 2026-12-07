package com.admin.server.framework.storage;

/**
 * 存储管理契约。
 *
 * <p>配置中心需要在运行时切换存储引擎、做连通性探测与健康状态展示，
 * 这些是「管理面」能力，不应让调用方直接依赖 {@link RoutingFileStorageService} 实现类。</p>
 */
public interface StorageAdminFacade {

    /** 按新配置重建存储驱动 */
    void reload(StorageConfig config);

    /** 探测指定配置的连通性，成功返回 null，失败返回原因 */
    String testConnectionDetail(StorageConfig config);

    /** 当前生效的存储配置 */
    StorageConfig getCurrentConfig();

    /** 当前存储类型：local / minio / oss / cos */
    String getStorageType();

    /** 最近一次健康检查结果 */
    Boolean getLastHealth();
}
