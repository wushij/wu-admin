import type { RouteRecordRaw } from 'vue-router'

/** model 子域业务路由（AI 模型配置） */
export const modelRoutes: RouteRecordRaw[] = [
  {
    path: 'ai/model',
    name: 'AiModel',
    component: () => import('./pages/index.vue'),
    meta: { title: 'AI 模型配置', icon: 'AiModel', permission: 'system:ai-model:list' },
  },
]
