import type { RouteRecordRaw } from 'vue-router'

/** org 子域业务路由（含历史 system/dept 兼容跳转） */
export const orgRoutes: RouteRecordRaw[] = [
  {
    path: 'system/org',
    name: 'SystemOrg',
    component: () => import('./pages/index.vue'),
    meta: { title: '组织管理', icon: 'OfficeBuilding', permission: 'system:dept:list' },
  },
  {
    path: 'system/dept',
    redirect: '/system/org',
  },
]
