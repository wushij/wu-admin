import { get, put, del } from '@/shared/http/client'
import type { NoticeVO } from '@/shared/messaging/types'

export function getMyNoticeList() {
  return get<NoticeVO[]>('/system/notice/my-list')
}

export function readNotice(id: number) {
  return put<boolean>('/system/notice/read', { id })
}

export function readAllNotice() {
  return put<boolean>('/system/notice/read-all')
}

export function deleteNotice(id: number) {
  return del<boolean>(`/system/notice/${id}`)
}

export interface MessageSummary {
  inboxCount?: number
  announceCount?: number
  chatCount?: number
  noticeCount?: number
  total?: number
}

/** 消息中心未读汇总（站内信 / 公告 / 私聊） */
export function getMessageSummary() {
  return get<MessageSummary>('/system/message/summary')
}
