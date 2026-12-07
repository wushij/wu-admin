import type { RouteRecordRaw } from 'vue-router'

/** approval 子域业务路由 */
export const approvalRoutes: RouteRecordRaw[] = [
  {
    path: 'system/approval',
    name: 'SystemApproval',
    component: () => import('./pages/index.vue'),
    meta: { title: '审批单中心', icon: 'Checked', permission: 'system:approval:list' },
  },
]
