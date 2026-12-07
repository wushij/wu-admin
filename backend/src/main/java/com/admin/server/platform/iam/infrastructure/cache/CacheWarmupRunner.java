package com.admin.server.platform.iam.infrastructure.cache;
import lombok.RequiredArgsConstructor;

import com.admin.server.platform.config.api.SysConfigCacheFacade;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;

/**
 * 应用启动后预热系统配置、字典全量 Redis 缓存
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class CacheWarmupRunner implements ApplicationRunner {

    private final SysConfigCacheFacade sysConfigCacheFacade;
    private final DictCacheService dictCacheService;

    @Override
    public void run(ApplicationArguments args) {
        log.info("开始预热 Redis 业务缓存...");
        sysConfigCacheFacade.refreshAll();
        dictCacheService.refreshAll();
        log.info("Redis 业务缓存预热完成");
    }
}
