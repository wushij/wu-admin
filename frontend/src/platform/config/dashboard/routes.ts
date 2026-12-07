import type { RouteRecordRaw } from 'vue-router'

/** dashboard 子域业务路由（工作台） */
export const dashboardRoutes: RouteRecordRaw[] = [
  {
    path: 'dashboard',
    name: 'Dashboard',
    component: () => import('./pages/index.vue'),
    meta: { title: '工作台', icon: 'dashboard' },
  },
]
