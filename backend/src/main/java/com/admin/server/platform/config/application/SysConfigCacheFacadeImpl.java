package com.admin.server.platform.config.application;
import com.admin.server.platform.config.api.SysConfigCacheFacade;

import com.admin.server.platform.config.infrastructure.cache.SysConfigCacheService;
import org.springframework.stereotype.Service;

/**
 * 系统配置缓存契约实现。
 */
@Service
public class SysConfigCacheFacadeImpl implements SysConfigCacheFacade {

    private final SysConfigCacheService sysConfigCacheService;

    public SysConfigCacheFacadeImpl(SysConfigCacheService sysConfigCacheService) {
        this.sysConfigCacheService = sysConfigCacheService;
    }

    @Override
    public void refreshAll() {
        sysConfigCacheService.refreshAll();
    }
}
