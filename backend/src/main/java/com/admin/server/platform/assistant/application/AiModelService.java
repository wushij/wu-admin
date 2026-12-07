package com.admin.server.platform.assistant.application;

import com.admin.server.common.core.PageResult;
import com.admin.server.platform.assistant.interfaces.vo.AiModelListModelsReqVO;
import com.admin.server.platform.assistant.interfaces.vo.AiModelPageReqVO;
import com.admin.server.platform.assistant.interfaces.vo.AiModelRespVO;
import com.admin.server.platform.assistant.interfaces.vo.AiModelSaveReqVO;
import com.admin.server.platform.assistant.interfaces.vo.AiModelTestReqVO;
import com.admin.server.platform.assistant.infrastructure.persistence.po.AiModelDO;

import java.util.List;

/**
 * AI 模型供应商配置管理
 */
public interface AiModelService {

    PageResult<AiModelRespVO> page(AiModelPageReqVO reqVO);

    /** 启用中的对话模型列表（供对话面板模型选择器使用） */
    List<AiModelRespVO> listEnabled();

    /** 启用中的向量模型列表（供知识库选择 embedding 模型） */
    List<AiModelRespVO> listEnabledEmbedding();

    AiModelRespVO detail(Long id);

    void create(AiModelSaveReqVO reqVO);

    void update(AiModelSaveReqVO reqVO);

    void delete(Long id);

    /** 设为全局默认模型（唯一性由本方法保证） */
    void setDefault(Long id);

    /** 连通性测试，返回往返延迟毫秒数 */
    long test(AiModelTestReqVO reqVO);

    /** 拉取供应商可用模型列表，用于配置表单的「获取模型」 */
    List<String> listModels(AiModelListModelsReqVO reqVO);

    /** 获取可用模型：modelId 为空时取默认模型，均校验启用状态 */
    AiModelDO getAvailableModel(Long modelId);

    /** 获取可用的向量模型：指定 ID 时校验类型必须为 embedding，否则取默认或首个启用的向量模型 */
    AiModelDO getAvailableEmbeddingModel(Long modelId);

    /** 解密模型的 API Key 明文 */
    String decryptApiKey(AiModelDO model);
}
