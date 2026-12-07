import { get, post, put, del } from '@/shared/http/request'
import type { PageResult } from '@/shared/http/types'
import type { AnnounceMyVO, AnnounceVO, MessagePageQuery } from '../types'

/** 系统公告子域接口（后端 AnnounceController） */

export type { AnnounceMyVO, AnnounceVO, MessagePageQuery } from '../types'

export interface AnnounceSendLog {
  channel?: string
  targetCount?: number
  successCount?: number
  sendTime?: string
}

/** 创建/更新公告请求体 */
export interface AnnounceSaveDTO {
  id?: number | null
  title: string
  content: string
  noticeType?: number
  channels?: string[]
  targetType?: number
  targetIds?: number[]
  status?: number
}

export function getAnnouncePage(params: MessagePageQuery) {
  return get<PageResult<AnnounceVO>>('/system/announce/page', params)
}

export function getMyAnnounce(params?: MessagePageQuery) {
  return get<PageResult<AnnounceMyVO>>('/system/announce/my', params)
}

export function getAnnounceDetail(id: number) {
  return get<AnnounceVO>(`/system/announce/${id}`)
}

export function createAnnounce(data: AnnounceSaveDTO) {
  return post('/system/announce', data)
}

export function updateAnnounce(data: AnnounceSaveDTO) {
  return put('/system/announce', data)
}

export function deleteAnnounce(id: number) {
  return del(`/system/announce/${id}`)
}

export function getRecycleAnnouncePage(params: { pageNo: number; pageSize: number; title?: string }) {
  return get<PageResult<AnnounceVO>>('/system/announce/recycle/page', params)
}

export function restoreAnnounce(id: number) {
  return put('/system/announce/restore', null, { params: { id } })
}

export function deleteAnnouncePermanent(id: number) {
  return del('/system/announce/delete-permanent', { params: { id } })
}

export function publishAnnounce(id: number) {
  return post(`/system/announce/${id}/publish`)
}

export function readAnnounce(id: number) {
  return post(`/system/announce/${id}/read`)
}

export function readAllAnnounce() {
  return post('/system/announce/read-all')
}

export function getAnnounceUnreadCount() {
  return get<number>('/system/announce/unread-count')
}

export function getAnnounceSendLogs(id: number) {
  return get<AnnounceSendLog[]>(`/system/announce/${id}/send-logs`)
}
