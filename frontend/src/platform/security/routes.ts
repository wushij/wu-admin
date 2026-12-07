import type { RouteRecordRaw } from 'vue-router'

/** security 模块业务路由（挂在 Layout children 下） */
export const securityRoutes: RouteRecordRaw[] = [
  {
    path: 'system/security-log',
    name: 'SystemSecurityLog',
    component: () => import('./pages/index.vue'),
    meta: { title: '安全风控', icon: 'Lock', permission: 'system:security:list' },
  },
]
