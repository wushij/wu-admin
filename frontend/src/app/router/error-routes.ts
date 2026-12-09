import type { RouteRecordRaw } from 'vue-router'

/** 全局错误页（无 Layout 全屏路由） */
export const errorRoutes: RouteRecordRaw[] = [
  {
    path: '/403',
    name: 'Forbidden',
    component: () => import('@/app/pages/403.vue'),
    meta: { title: '无权限访问', requiresAuth: false },
  },
  {
    path: '/404',
    name: 'NotFound',
    component: () => import('@/app/pages/404.vue'),
    meta: { title: '页面不存在', requiresAuth: false },
  },
  {
    path: '/503',
    name: 'ServiceUnavailable',
    component: () => import('@/app/pages/503.vue'),
    meta: { title: '服务暂不可用', requiresAuth: false },
  },
]
