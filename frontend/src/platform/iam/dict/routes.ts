import type { RouteRecordRaw } from 'vue-router'

/** dict 子域业务路由 */
export const dictRoutes: RouteRecordRaw[] = [
  {
    path: 'system/dict',
    name: 'SystemDict',
    component: () => import('./pages/index.vue'),
    meta: { title: '字典管理', icon: 'Collection', permission: 'system:dict:list' },
  },
]
