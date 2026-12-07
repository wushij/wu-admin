/**
 * business/workorder 公开 Facade。
 *
 * 跨模块仅允许经本文件引用（R1）。
 * 数据层与类型已下沉 shared/workorder，避免主包注册回收站时反向依赖分包。
 */
export type {
  TicketVO,
  TicketPageQuery,
  TicketCommentVO,
  AssigneeOptionVO,
  ApprovalVO,
  ApprovalRecordVO,
  ApprovalPageQuery,
} from '@/shared/workorder'
