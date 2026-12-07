package com.admin.server.platform.assistant.interfaces.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * AI 模型配置出参（apiKey 仅返回掩码，绝不回传明文/密文）
 */
@Data
public class AiModelRespVO {
    private Long id;
    private String name;
    private String provider;
    /** 接入协议: openai（OpenAI 兼容）/anthropic（Anthropic Messages） */
    private String protocol;
    /** 模型类型: chat=对话模型 / embedding=向量模型 */
    private String modelType;
    private String modelName;
    private String baseUrl;
    /** 自定义请求路径模板，支持 {model} 占位 */
    private String pathTemplate;
    /** 额外请求头 JSON */
    private String extraHeaders;
    /** API Key 掩码（如 sk-a***x9f2），未配置时为空串 */
    private String apiKeyMasked;
    /** 是否已配置 API Key（编辑时前端据此显示「留空不修改」占位） */
    private Boolean hasApiKey;
    private Double temperature;
    private Integer maxTokens;
    /** 向量维度（向量模型） */
    private Integer dimension;
    /** 向量化批量大小（向量模型） */
    private Integer batchSize;
    private String systemPrompt;
    private Integer isDefault;
    private Integer status;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
