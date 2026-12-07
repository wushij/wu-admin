import { get, post, del, put } from '@/shared/http/client'
import type { PageResult } from '@/shared/http/types'
import { uploadFile as uniUpload } from '@/shared/http/upload'

import type { FilePageQuery } from './types'
import type { FileRecord } from '@/shared/contracts/file'

export type { FileRecord } from '@/shared/contracts/file'


export interface FileGroupVO {
  id: number
  name: string
  sort?: number
  fileCount?: number
  createTime?: string
  updateTime?: string
}

export interface FileGroupListResult {
  groups: FileGroupVO[]
  ungroupedCount: number
}

export interface FileGroupSaveDTO {
  id?: number
  name: string
}

export function getFileText(id: number) {
  return get<string>(`/system/file/text/${id}`)
}

/** 文件分组列表（包含未分组数量），fileCategory 可选 */
export function getFileGroupList(fileCategory?: string) {
  return get<FileGroupListResult>(
    '/system/file-group/list',
    fileCategory ? { fileCategory } : undefined,
  )
}

/** 新增文件分组 */
export function createFileGroup(data: FileGroupSaveDTO) {
  return post<boolean>('/system/file-group', data)
}

/** 编辑文件分组 */
export function updateFileGroup(data: FileGroupSaveDTO) {
  return put<boolean>('/system/file-group', data)
}

/** 删除文件分组（组内文件回到未分组） */
export function deleteFileGroup(id: number) {
  return del<boolean>(`/system/file-group/${id}`)
}

export function pageFileByGroup(params: FilePageQuery) {
  return get<PageResult<FileRecord>>('/system/file/page-by-group', params)
}

export function uploadSysFile(filePath: string, groupId?: number) {
  return uniUpload<FileRecord>({
    url: '/system/file/upload',
    filePath,
    formData: groupId ? { groupId: String(groupId) } : undefined,
  })
}

export function deleteFile(id: number) {
  return del(`/system/file/${id}`)
}

/** 批量删除文件 */
export function deleteFileBatch(ids: number[]) {
  return del<boolean>('/system/file/batch', { data: ids })
}

/** 批量移动文件到指定分组；groupId 为 null 表示移动到未分组 */
export function moveFiles(fileIds: number[], groupId: number | null) {
  return post<boolean>('/system/file/move', { fileIds, groupId })
}

/** 重命名文件（newName 为完整文件名） */
export function renameFile(id: number, newName: string) {
  return put<boolean>(`/system/file/${id}/rename`, { newName })
}

export function getRecycleFilePage(params: { pageNo?: number; pageSize?: number; originalName?: string }) {
  return get<PageResult<FileRecord>>('/system/file/recycle/page', params)
}

export function restoreFile(id: number) {
  return put('/system/file/restore', null, { params: { id } })
}

export function deleteFilePermanent(id: number) {
  return del('/system/file/delete-permanent', { params: { id } })
}
