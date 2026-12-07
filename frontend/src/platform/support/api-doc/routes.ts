import type { RouteRecordRaw } from 'vue-router'

/** api-doc 子域业务路由 */
export const apiDocRoutes: RouteRecordRaw[] = [
  {
    path: 'tool/api-doc',
    name: 'ToolApiDoc',
    component: () => import('./pages/index.vue'),
    meta: { title: '接口文档', icon: 'Connection', permission: 'tool:apiDoc:view' },
  },
]
