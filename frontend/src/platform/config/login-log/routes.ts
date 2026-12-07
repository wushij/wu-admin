import type { RouteRecordRaw } from 'vue-router'

/** login-log 子域业务路由 */
export const loginLogRoutes: RouteRecordRaw[] = [
  {
    path: 'system/login-log',
    name: 'SystemLoginLog',
    component: () => import('./pages/index.vue'),
    meta: { title: '登录日志', icon: 'Promotion', permission: 'system:loginLog:list' },
  },
]
