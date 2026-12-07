import { get, del } from '@/shared/http/client'

import type { PageResult } from '@/shared/http/types'
import type { OperLogPageQuery, OperLogVO } from '@/platform/support/operlog/types'

export function pageOperLog(params: OperLogPageQuery) {
  return get<PageResult<OperLogVO>>('/system/oper-log/page', params)
}

export function deleteOperLog(id: number) {
  return del<boolean>(`/system/oper-log/${id}`)
}

export function cleanOperLog() {
  return del<boolean>('/system/oper-log/clean')
}
