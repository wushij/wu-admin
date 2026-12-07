package com.admin.server.platform.config.api;

import java.util.List;
import java.util.Map;

/**
 * 系统配置读取契约。
 *
 * <p>底座对外只暴露「按配置组 + 字段读取」的通用能力，消费方在此基础上
 * 定义自己的语义化 Port（如 {@code ApprovalConfigPort}），不再直接注入
 * 1013 行的 {@code SystemConfigHelper} 上帝类。</p>
 *
 * <p>迁移到 {@code platform/config/api/ConfigFacade} 后本接口位置调整，方法签名不变。</p>
 */
public interface ConfigFacade {

    /**
     * 读取字符串字段。
     */
    String getString(String groupCode, String field, String defaultValue);

    /**
     * 读取整数字段。
     */
    int getInt(String groupCode, String field, int defaultValue);

    /**
     * 读取布尔字段。
     */
    boolean getBoolean(String groupCode, String field, boolean defaultValue);

    /**
     * 读取字符串数组字段，空值返回空列表。
     */
    List<String> getStringList(String groupCode, String field);

    /**
     * 读取整个配置分组的键值快照。
     */
    Map<String, Object> getGroupMap(String groupCode);
}
