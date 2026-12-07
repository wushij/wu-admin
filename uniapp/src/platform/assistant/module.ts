import type { AppModule } from '@/shared/contracts/module'
import { ROUTES } from '@/shared/contracts/routes'

export default {
  name: 'assistant',
  quickEntries: [
    {
      key: 'ai-model',
      group: 'ai',
      order: 50,
      name: 'AI 模型配置',
      desc: '供应商接入',
      permission: 'system:ai-model:list',
      icon: 'setting-o',
      theme: 'ai',
      path: ROUTES.ASSISTANT.MODEL_LIST,
    },
    {
      key: 'ai-knowledge',
      group: 'ai',
      order: 51,
      name: 'AI 知识库',
      desc: '知识库与切片管理',
      permission: 'system:ai-knowledge:list',
      icon: 'notes-o',
      theme: 'ai',
      path: ROUTES.ASSISTANT.KNOWLEDGE_LIST,
    },
  ],
} satisfies AppModule
