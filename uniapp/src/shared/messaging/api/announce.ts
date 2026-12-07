import { get, post, put, del } from '@/shared/http/client'
import type { PageQuery, PageResult } from '@/shared/http/types'
import type { AnnounceMyVO, AnnounceSaveDTO, AnnounceVO } from '@/shared/messaging/types'

export interface AnnounceDetail {
  id: number
  title: string
  content: string
  noticeType?: number
  createName?: string
  createTime?: string
  createAvatar?: string
}

export interface MessagePageQuery extends PageQuery {
  title?: string
  noticeType?: number | null
  status?: number | null
  isRead?: number | null
}

export interface AnnounceSendLog {
  channel?: string
  targetCount?: number
  successCount?: number
  sendTime?: string
}

export function getAnnouncePage(params: MessagePageQuery) {
  return get<PageResult<AnnounceVO>>('/system/announce/page', params)
}

export function getMyAnnounce(params?: MessagePageQuery) {
  return get<PageResult<AnnounceMyVO>>('/system/announce/my', params)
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

export function publishAnnounce(id: number) {
  return post(`/system/announce/${id}/publish`)
}

export function getAnnounceSendLogs(id: number) {
  return get<AnnounceSendLog[]>(`/system/announce/${id}/send-logs`)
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

export function getAnnounceDetail(id: number) {
  return get<AnnounceDetail>(`/system/announce/${id}`)
}

export function getAnnounceAdminDetail(id: number) {
  return get<AnnounceVO>(`/system/announce/${id}`)
}

export function readAnnounce(id: number) {
  return post<boolean>(`/system/announce/${id}/read`)
}

export function readAllAnnounce() {
  return post<boolean>('/system/announce/read-all')
}
