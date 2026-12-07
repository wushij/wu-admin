package com.admin.server.platform.config.application;

import cn.hutool.json.JSONObject;
import com.admin.server.platform.config.api.AssistantConfigPort;
import com.admin.server.platform.config.application.SystemConfigHelper;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * AI 助手配置端口实现：过渡期委托 config 的 {@link SystemConfigHelper}。
 */
@Component
public class AssistantConfigProvider implements AssistantConfigPort {

    private final SystemConfigHelper systemConfigHelper;

    public AssistantConfigProvider(SystemConfigHelper systemConfigHelper) {
        this.systemConfigHelper = systemConfigHelper;
    }

    @Override
    public int getAiChatPerUserMinute() {
        return systemConfigHelper.getAiChatPerUserMinute();
    }

    @Override
    public long getAiTokensPerUserDaily() {
        return systemConfigHelper.getAiTokensPerUserDaily();
    }

    @Override
    public Map<Long, Long> getAiRoleTokenQuotas() {
        return systemConfigHelper.getAiRoleTokenQuotas();
    }

    @Override
    public String getAiGlobalKnowledge() {
        return systemConfigHelper.getAiGlobalKnowledge();
    }

    @Override
    public String getAiAnswerScope() {
        return systemConfigHelper.getAiAnswerScope();
    }

    @Override
    public JSONObject getGroupJson(String groupCode) {
        return systemConfigHelper.getGroupJson(groupCode);
    }

    @Override
    public String getSm4SecretKey() {
        return systemConfigHelper.getSm4SecretKey();
    }
}
