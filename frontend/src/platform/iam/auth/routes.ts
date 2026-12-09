import type { RouteRecordRaw } from 'vue-router'

/** auth 子域全屏路由（登录 / 注册 / 忘记密码） */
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
  {
    path: '/forgot-password',
    name: 'ForgotPassword',
    component: () => import('./pages/forgot-password.vue'),
    meta: { title: '忘记密码', requiresAuth: false },
  },
]
