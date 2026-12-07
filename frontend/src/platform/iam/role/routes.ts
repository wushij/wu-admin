import type { RouteRecordRaw } from 'vue-router'

/** role 子域业务路由 */
export const roleRoutes: RouteRecordRaw[] = [
  {
    path: 'system/role',
    name: 'SystemRole',
    component: () => import('./pages/index.vue'),
    meta: { title: '角色管理', icon: 'UserFilled', permission: 'system:role:list' },
  },
]
