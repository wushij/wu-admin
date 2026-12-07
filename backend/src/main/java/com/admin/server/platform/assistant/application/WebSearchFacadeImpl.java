package com.admin.server.platform.assistant.application;
import com.admin.server.platform.assistant.api.WebSearchFacade;

import com.admin.server.platform.assistant.api.search.CustomWebSearchEngineConfig;
import com.admin.server.platform.assistant.api.search.TavilyUsageVO;
import com.admin.server.platform.assistant.api.search.WebSearchTestResultVO;
import com.admin.server.platform.assistant.application.search.impl.CustomWebSearchExecutor;
import com.admin.server.platform.assistant.application.search.impl.TavilyWebSearchService;
import org.springframework.stereotype.Service;

/**
 * 联网搜索契约实现。
 */
@Service
public class WebSearchFacadeImpl implements WebSearchFacade {

    private final TavilyWebSearchService tavilyWebSearchService;
    private final CustomWebSearchExecutor customWebSearchExecutor;

    public WebSearchFacadeImpl(TavilyWebSearchService tavilyWebSearchService,
                               CustomWebSearchExecutor customWebSearchExecutor) {
        this.tavilyWebSearchService = tavilyWebSearchService;
        this.customWebSearchExecutor = customWebSearchExecutor;
    }

    @Override
    public TavilyUsageVO queryTavilyUsage(String apiKey) {
        return tavilyWebSearchService.queryUsage(apiKey);
    }

    @Override
    public WebSearchTestResultVO testCustomEngine(CustomWebSearchEngineConfig engine, String query) {
        return customWebSearchExecutor.testEngine(engine, query);
    }
}
