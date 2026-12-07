package com.admin.server.platform.config.api;

import cn.hutool.json.JSONObject;

import java.util.Map;

/**
 * AI 助手配置端口（消费方定义，config 实现）。
 */
public interface AssistantConfigPort {

    String GROUP_THIRD_PARTY = "thirdParty";

    int getAiChatPerUserMinute();

    long getAiTokensPerUserDaily();

    Map<Long, Long> getAiRoleTokenQuotas();

    String getAiGlobalKnowledge();

    String getAiAnswerScope();

    /** 读取任意配置组 JSON（AI 厂商/检索配置） */
    JSONObject getGroupJson(String groupCode);

    /** 模型密钥加密用的 SM4 密钥 */
    String getSm4SecretKey();
}
