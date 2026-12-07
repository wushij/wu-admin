import { get, del } from '@/shared/http/client'

import type { PageResult } from '@/shared/http/types'
import type { LoginLogPageQuery, LoginLogVO } from '@/platform/config/login-log/types'

export function getLoginLogList(params: LoginLogPageQuery) {
  return get<PageResult<LoginLogVO>>('/system/login-log/list', params)
}

export function deleteLoginLog(id: number) {
  return del<boolean>(`/system/login-log/${id}`)
}

export function clearLoginLog() {
  return del<boolean>('/system/login-log/clear')
}
