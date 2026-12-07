import type { RouteRecordRaw } from 'vue-router'

/** ticket 子域业务路由 */
export const ticketRoutes: RouteRecordRaw[] = [
  {
    path: 'system/ticket',
    name: 'SystemTicket',
    component: () => import('./pages/index.vue'),
    meta: { title: '工单管理', icon: 'Tickets', permission: 'system:ticket:list' },
  },
]
