package com.admin.server.platform.config.api;

/**
 * 系统配置缓存契约（供启动预热、手动刷新场景调用）。
 */
public interface SysConfigCacheFacade {

    void refreshAll();
}
