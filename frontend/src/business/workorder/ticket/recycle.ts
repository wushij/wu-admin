import { Tickets } from '@element-plus/icons-vue'
import type { RecycleContributor } from '@/shared/contracts/recycle'
import { getRecycleTicketPage, restoreTicket, deleteTicketPermanent } from './api'

/** ticket 子域的回收站资源贡献 */
export const ticketRecycleContributors: RecycleContributor[] = [
  {
    key: 'ticket',
    label: '工单',
    icon: Tickets,
    accent: 'ticket',
    permission: 'system:ticket:list',
    deletePermission: 'system:ticket:delete',
    columns: [
      { prop: 'ticketNo', label: '工单号', width: 180 },
      { prop: 'title', label: '标题', minWidth: 160 },
      { prop: 'status', label: '状态', width: 100, dictType: 'sys_ticket_status', tag: true },
      { prop: 'updateTime', label: '删除时间', width: 180 },
    ],
    searchFields: [{ key: 'title', label: '标题', placeholder: '请输入工单标题' }],
    fetchPage: (p) => getRecycleTicketPage(p as never) as unknown as Promise<never>,
    restore: restoreTicket,
    deletePermanent: deleteTicketPermanent,
  },
]
