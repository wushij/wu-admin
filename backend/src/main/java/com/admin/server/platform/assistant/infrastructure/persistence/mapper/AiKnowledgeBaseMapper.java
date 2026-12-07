package com.admin.server.platform.assistant.infrastructure.persistence.mapper;

import com.admin.server.platform.assistant.infrastructure.persistence.po.AiKnowledgeBaseDO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 知识库 Mapper
 */
@Mapper
public interface AiKnowledgeBaseMapper extends BaseMapper<AiKnowledgeBaseDO> {
}
