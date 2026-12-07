import type { RouteRecordRaw } from 'vue-router'

/** announce 子域业务路由（系统通知） */
export const announceRoutes: RouteRecordRaw[] = [
  {
    path: 'message/notice',
    name: 'MessageNotice',
    component: () => import('./pages/index.vue'),
    meta: { title: '系统通知', icon: 'Notification', permission: 'system:announce:list' },
  },
]
