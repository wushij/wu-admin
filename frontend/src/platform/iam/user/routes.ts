import type { RouteRecordRaw } from 'vue-router'

/** user 子域业务路由 */
export const userRoutes: RouteRecordRaw[] = [
  {
    path: 'system/user',
    name: 'SystemUser',
    component: () => import('./pages/index.vue'),
    meta: { title: '用户管理', icon: 'user', permission: 'system:user:list' },
  },
]
