import type { RouteRecordRaw } from 'vue-router'

/** gen 子域业务路由 */
export const genRoutes: RouteRecordRaw[] = [
  {
    path: 'tool/gen',
    name: 'ToolGen',
    component: () => import('./pages/index.vue'),
    meta: { title: '代码生成', icon: 'SetUp', permission: 'tool:gen:list' },
  },
]
