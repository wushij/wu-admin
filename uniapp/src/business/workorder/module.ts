import type { AppModule } from '@/shared/contracts/module'
import { ROUTES } from '@/shared/contracts/routes'
import { workorderRecycleContributors } from './recycle'

export default {
  name: 'workorder',
  quickEntries: [
    {
      key: 'approval',
      group: 'workflow',
      order: 60,
      name: '审批中心',
      desc: '流程审批',
      permission: 'system:approval:list',
      icon: 'completed',
      theme: 'approval',
      path: ROUTES.WORKORDER.APPROVAL_LIST,
    },
    {
      key: 'ticket',
      group: 'workflow',
      order: 61,
      name: '工单管理',
      desc: '处理与流转',
      permission: 'system:ticket:list',
      icon: 'records-o',
      theme: 'ticket',
      path: ROUTES.WORKORDER.TICKET_LIST,
    },
  ],
  recycleContributors: workorderRecycleContributors,
} satisfies AppModule
