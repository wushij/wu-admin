package com.admin.server.platform.assistant.infrastructure.persistence.mapper;

import com.admin.server.platform.assistant.infrastructure.persistence.po.AiKnowledgeDocumentDO;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 知识库文档 Mapper
 */
@Mapper
public interface AiKnowledgeDocumentMapper extends BaseMapper<AiKnowledgeDocumentDO> {
}
