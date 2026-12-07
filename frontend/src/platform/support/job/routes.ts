import type { RouteRecordRaw } from 'vue-router'

/** job 子域业务路由（path 保持历史 monitor/job） */
export const jobRoutes: RouteRecordRaw[] = [
  {
    path: 'monitor/job',
    name: 'MonitorJob',
    component: () => import('./pages/index.vue'),
    meta: { title: '定时任务', icon: 'Timer', permission: 'monitor:job:list' },
  },
]
