import { get, put } from '@/shared/http/request'
import type { PageQuery, PageResult } from '@/shared/http/types'

export interface NoticeVO {
  id: number
  title: string
  content: string
  bizType?: string
  bizId?: number
  userId?: number
  isRead?: number
  readStatus?: number
  createTime?: string
}

/** 站内信 / 公告 / 聊天未读汇总（后端 MessageController） */
export interface MessageSummary {
  inboxCount?: number
  announceCount?: number
  chatCount?: number
  noticeCount?: number
  total?: number
}

export function getMessageSummary() {
  return get<MessageSummary>('/system/message/summary')
}

export interface NoticePageQuery extends PageQuery {
  title?: string
  bizType?: string
  isRead?: number | null
}

export function getUnreadNoticeCount() {
  return get<number>('/system/notice/unread-count')
}

export function getMyNoticeList() {
  return get<NoticeVO[]>('/system/notice/my-list')
}

export function readNotice(id: number) {
  return put('/system/notice/read', { id })
}

export function readAllNotice() {
  return put('/system/notice/read-all')
}

export function getNoticePage(params: NoticePageQuery) {
  return get<PageResult<NoticeVO>>('/system/notice/page', params)
}
