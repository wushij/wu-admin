import type { RouteRecordRaw } from 'vue-router'

/** recycle 子域业务路由（回收中心） */
export const recycleRoutes: RouteRecordRaw[] = [
  {
    path: 'system/recycle',
    name: 'SystemRecycle',
    component: () => import('./pages/index.vue'),
    meta: { title: '回收中心', icon: 'Delete', permission: 'system:recycle:list' },
  },
]
