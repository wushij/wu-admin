import type { RouteRecordRaw } from 'vue-router'

/** operlog 子域业务路由 */
export const operlogRoutes: RouteRecordRaw[] = [
  {
    path: 'system/oper-log',
    name: 'SystemOperLog',
    component: () => import('./pages/index.vue'),
    meta: { title: '操作日志', icon: 'EditPen', permission: 'system:operLog:list' },
  },
]
