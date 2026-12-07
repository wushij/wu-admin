import type { RecycleContributor } from '@/shared/contracts/recycle'
import { getRecycleTicketPage, restoreTicket, deleteTicketPermanent } from '@/shared/workorder/ticket/api'
import { getRecycleApprovalPage, restoreApproval, deleteApprovalPermanent } from '@/shared/workorder/approval/api'

export const workorderRecycleContributors: RecycleContributor[] = [
  {
    key: 'ticket',
    label: '工单',
    theme: 'ticket',
    icon: 'notes-o',
    listPerm: 'system:ticket:list',
    deletePerm: 'system:ticket:delete',
    titleField: 'title',
    subField: 'ticketNo',
    subFieldLabel: '工单号',
    searchFields: [{ key: 'title', label: '标题', placeholder: '请输入工单标题' }],
    detailFields: [
      { prop: 'ticketNo', label: '工单号' },
      { prop: 'title', label: '标题' },
      { prop: 'status', label: '状态', dictType: 'sys_ticket_status', tag: true },
      { prop: 'updateTime', label: '删除时间', format: 'datetime' },
    ],
    fetchPage: (p) => getRecycleTicketPage(p as never) as never,
    restore: restoreTicket,
    deletePermanent: deleteTicketPermanent,
  },
  {
    key: 'approval',
    label: '审批',
    theme: 'approval',
    icon: 'completed',
    listPerm: 'system:approval:list',
    deletePerm: 'system:approval:delete',
    titleField: 'title',
    subField: 'formNo',
    subFieldLabel: '单号',
    searchFields: [{ key: 'title', label: '标题', placeholder: '请输入审批标题' }],
    detailFields: [
      { prop: 'formNo', label: '单号' },
      { prop: 'title', label: '标题' },
      { prop: 'formType', label: '类型', dictType: 'sys_approval_form_type', tag: true },
      { prop: 'updateTime', label: '删除时间', format: 'datetime' },
    ],
    fetchPage: (p) => getRecycleApprovalPage(p as never) as never,
    restore: restoreApproval,
    deletePermanent: deleteApprovalPermanent,
  },
]
