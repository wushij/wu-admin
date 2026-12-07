import type { RouteRecordRaw } from 'vue-router'

/** file 子域业务路由 */
export const fileRoutes: RouteRecordRaw[] = [
  {
    path: 'system/file',
    name: 'SystemFile',
    component: () => import('./pages/index.vue'),
    meta: { title: '文件列表', icon: 'DocumentCopy', permission: 'sys:file:list' },
  },
]
