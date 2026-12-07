import type { RouteRecordRaw } from 'vue-router'
import { chatRoutes } from './chat/routes'
import { announceRoutes } from './announce/routes'

/** messaging 模块路由聚合（chat / announce 子域各自维护 routes.ts） */
export const messagingRoutes: RouteRecordRaw[] = [...chatRoutes, ...announceRoutes]
