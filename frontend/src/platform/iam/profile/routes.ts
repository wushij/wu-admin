import type { RouteRecordRaw } from 'vue-router'

/** profile 子域业务路由 */
export const profileRoutes: RouteRecordRaw[] = [
  {
    path: 'profile',
    name: 'Profile',
    component: () => import('./pages/index.vue'),
    meta: { title: '个人中心', icon: 'User' },
  },
]
