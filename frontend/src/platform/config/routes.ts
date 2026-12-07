import type { RouteRecordRaw } from 'vue-router'
import { dashboardRoutes } from './dashboard/routes'
import { settingsRoutes } from './settings/routes'
import { loginLogRoutes } from './login-log/routes'

/** config 模块路由聚合（dashboard / settings / login-log 子域各自维护 routes.ts） */
export const configRoutes: RouteRecordRaw[] = [
  ...dashboardRoutes,
  ...settingsRoutes,
  ...loginLogRoutes,
]
