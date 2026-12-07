import type { RouteRecordRaw } from 'vue-router'

/** menu 子域业务路由 */
export const menuRoutes: RouteRecordRaw[] = [
  {
    path: 'system/menu',
    name: 'SystemMenu',
    component: () => import('./pages/index.vue'),
    meta: { title: '菜单管理', icon: 'Menu', permission: 'system:menu:list' },
  },
]
