package com.admin.server.platform.assistant.api;

import com.admin.server.platform.assistant.api.search.CustomWebSearchEngineConfig;
import com.admin.server.platform.assistant.api.search.TavilyUsageVO;
import com.admin.server.platform.assistant.api.search.WebSearchTestResultVO;

/**
 * 联网搜索契约（供配置中心测试连通性、查询额度）。
 */
public interface WebSearchFacade {

    TavilyUsageVO queryTavilyUsage(String apiKey);

    WebSearchTestResultVO testCustomEngine(CustomWebSearchEngineConfig engine, String query);
}
