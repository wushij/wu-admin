import type { RouteRecordRaw } from 'vue-router'

/** knowledge 子域业务路由（知识库列表与详情） */
export const knowledgeRoutes: RouteRecordRaw[] = [
  {
    path: 'ai/knowledge',
    name: 'AiKnowledge',
    component: () => import('./pages/index.vue'),
    meta: { title: 'AI 知识库', icon: 'Reading', permission: 'system:ai-knowledge:list' },
  },
  {
    path: 'ai/knowledge/:id',
    name: 'AiKnowledgeDetail',
    component: () => import('./pages/detail/index.vue'),
    meta: { title: '知识库详情', icon: 'Reading', permission: 'system:ai-knowledge:list' },
  },
]
