/** 子域领域类型（从上帝类型文件拆解） */

export interface TicketVO {
  id: number
  ticketNo?: string
  title?: string
  description?: string
  priority?: string
  status?: string
  creatorUserId?: number
  assigneeUserId?: number
  creatorName?: string
  assigneeName?: string
  deadline?: string
  closedTime?: string
  createTime?: string
  updateTime?: string
}

export interface TicketSaveDTO {
  id?: number | null
  title: string
  description?: string
  priority?: string
  assigneeUserId?: number | null
  deadline?: string | null
}

export interface TicketCommentVO {
  id: number
  ticketId?: number
  userId?: number
  username?: string
  content?: string
  createTime?: string
}

export interface TicketCommentCreateDTO {
  ticketId: number
  content: string
}

export interface AssigneeOptionVO {
  id: number
  username?: string
  nickname?: string
}

export interface TicketPageQuery {
  pageNo?: number
  pageSize?: number
  title?: string
  status?: string
  priority?: string
}
