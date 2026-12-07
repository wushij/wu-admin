import type { RouteRecordRaw } from 'vue-router'

/** settings 子域业务路由（系统配置） */
export const settingsRoutes: RouteRecordRaw[] = [
  {
    path: 'system/config',
    name: 'SystemConfig',
    component: () => import('./pages/index.vue'),
    meta: { title: '系统配置', icon: 'Tools', permission: 'system:config:list' },
  },
]
