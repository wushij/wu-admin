package com.admin.server.platform.support.application.monitor;

import com.admin.server.platform.support.interfaces.vo.CacheInfoVO;
import com.admin.server.platform.support.interfaces.vo.CacheKeysVO;
import com.admin.server.platform.support.interfaces.vo.CacheStatsVO;
import com.admin.server.platform.support.interfaces.vo.CacheValueVO;

/**
 * Redis 缓存监控
 */
public interface CacheMonitorService {

    CacheStatsVO getStats();

    CacheInfoVO getInfo();

    CacheKeysVO scanKeys(String pattern, int limit);

    CacheValueVO getValue(String key);

    void deleteKey(String key);
}
