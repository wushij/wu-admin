import type { RouteRecordRaw } from 'vue-router'

/** auth 子域全屏路由（登录 / 注册） */
export const authPublicRoutes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('./pages/login.vue'),
    meta: { title: '登录', requiresAuth: false },
  },
  {
    path: '/register',
    name: 'Register',
    component: () => import('./pages/register.vue'),
    meta: { title: '注册', requiresAuth: false },
  },
]
