import type { RouteRecordRaw } from 'vue-router'
import { modelRoutes } from './model/routes'
import { knowledgeRoutes } from './knowledge/routes'

/** assistant 模块路由聚合（model / knowledge 子域各自维护 routes.ts） */
export const assistantRoutes: RouteRecordRaw[] = [...modelRoutes, ...knowledgeRoutes]
