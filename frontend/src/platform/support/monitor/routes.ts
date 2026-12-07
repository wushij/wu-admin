import type { RouteRecordRaw } from 'vue-router'

/** monitor 子域业务路由（4 个独立监控页） */
export const monitorRoutes: RouteRecordRaw[] = [
  {
    path: 'monitor/api-access',
    name: 'MonitorApiAccess',
    component: () => import('./api-access/pages/index.vue'),
    meta: { title: 'API访问统计', icon: 'DataLine', permission: 'monitor:apiAccess:list' },
  },
  {
    path: 'monitor/online',
    name: 'MonitorOnline',
    component: () => import('./online/pages/index.vue'),
    meta: { title: '在线用户', icon: 'User', permission: 'monitor:online:list' },
  },
  {
    path: 'monitor/cache',
    name: 'MonitorCache',
    component: () => import('./cache/pages/index.vue'),
    meta: { title: '缓存监控', icon: 'Coin', permission: 'monitor:cache:list' },
  },
  {
    path: 'monitor/server',
    name: 'MonitorServer',
    component: () => import('./server/pages/index.vue'),
    meta: { title: '服务监控', icon: 'Monitor', permission: 'monitor:server:list' },
  },
]
