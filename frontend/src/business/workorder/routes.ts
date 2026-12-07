import type { RouteRecordRaw } from 'vue-router'
import { ticketRoutes } from './ticket/routes'
import { approvalRoutes } from './approval/routes'

/** workorder 模块路由聚合（ticket / approval 子域各自维护 routes.ts） */
export const workorderRoutes: RouteRecordRaw[] = [...ticketRoutes, ...approvalRoutes]
