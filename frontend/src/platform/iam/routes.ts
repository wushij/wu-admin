import type { RouteRecordRaw } from 'vue-router'
import { authPublicRoutes } from './auth/routes'
import { profileRoutes } from './profile/routes'
import { userRoutes } from './user/routes'
import { roleRoutes } from './role/routes'
import { menuRoutes } from './menu/routes'
import { orgRoutes } from './org/routes'
import { dictRoutes } from './dict/routes'

/**
 * iam 模块路由聚合。
 *
 * <p>各子域在自身目录维护 routes.ts，本文件只做拼接，避免单文件随子域增多而膨胀。</p>
 */
export const iamPublicRoutes: RouteRecordRaw[] = [...authPublicRoutes]

export const iamRoutes: RouteRecordRaw[] = [
  ...profileRoutes,
  ...userRoutes,
  ...roleRoutes,
  ...menuRoutes,
  ...orgRoutes,
  ...dictRoutes,
]
