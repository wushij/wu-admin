/**
 * shared/workorder 公开出口。
 *
 * 工单与审批的数据层由主包（回收站注册）与 workorder 各分包共同使用，
 * 页面与页面级 composables 仍保留在 business/workorder 分包内部。
 */
export {
  getTicketPage,
  getTicketAssigneeOptions,
  createTicket,
  getTicket,
  transitionTicket,
  getTicketComments,
  createTicketComment,
  deleteTicket,
  getRecycleTicketPage,
  restoreTicket,
  deleteTicketPermanent,
} from './ticket/api'
export * from './ticket/types'
export {
  getApprovalPage,
  getApproval,
  getApprovalRecords,
  getApprovalApproverOptions,
  createApproval,
  approveApproval,
  archiveApproval,
  deleteApproval,
  getRecycleApprovalPage,
  restoreApproval,
  deleteApprovalPermanent,
  type ApprovalApproverOptionVO,
} from './approval/api'
export * from './approval/types'
