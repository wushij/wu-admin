package com.admin.server.platform.assistant.infrastructure.persistence.po;

import com.admin.server.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 模型供应商配置 DO，映射 sys_ai_model
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_ai_model")
public class AiModelDO extends BaseDO {
    /** 配置名称（展示用，如「DeepSeek 官方」） */
    private String name;
    /** 供应商标识（仅用于展示与筛选，允许任意取值，不限制模型厂商） */
    private String provider;
    /** 接入协议: openai（OpenAI 兼容）/anthropic（Anthropic Messages） */
    private String protocol;
    /** 模型类型：chat=对话模型 / embedding=向量模型 */
    private String modelType;
    /** 模型名称（如 deepseek-v4.1-flash / glm-5.3 / claude-4.6） */
    private String modelName;
    /** API 基础地址（不含具体接口路径） */
    private String baseUrl;
    /** 自定义请求路径模板，支持 {model} 占位；为空按协议内置规则拼接 */
    private String pathTemplate;
    /** 额外请求头 JSON，如 {"HTTP-Referer":"https://example.com"} */
    private String extraHeaders;
    /** API 密钥（SM4-GCM 加密存储） */
    private String apiKey;
    /** 采样温度 0~2 */
    private Double temperature;
    /** 单次回复最大 Token 数 */
    private Integer maxTokens;
    /** 向量维度（向量模型必填，0=未声明） */
    private Integer dimension;
    /** 向量化批量大小（单次请求文本条数） */
    private Integer batchSize;
    /** 系统提示词（角色设定） */
    private String systemPrompt;
    /** 是否默认模型 0:否 1:是（同类型内唯一） */
    private Integer isDefault;
    /** 状态 0:禁用 1:启用 */
    private Integer status;
    /** 备注 */
    private String remark;
}
