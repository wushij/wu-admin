import type { RouteRecordRaw } from 'vue-router'
import { fileRoutes } from './file/routes'
import { recycleRoutes } from './recycle/routes'
import { operlogRoutes } from './operlog/routes'
import { monitorRoutes } from './monitor/routes'
import { jobRoutes } from './job/routes'
import { genRoutes } from './gen/routes'
import { apiDocRoutes } from './api-doc/routes'

/**
 * support 模块路由聚合。
 *
 * <p>各子域在自身目录维护 routes.ts，本文件只做拼接。</p>
 */
export const supportRoutes: RouteRecordRaw[] = [
  ...fileRoutes,
  ...recycleRoutes,
  ...operlogRoutes,
  ...monitorRoutes,
  ...jobRoutes,
  ...genRoutes,
  ...apiDocRoutes,
]
