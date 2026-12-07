import { get } from '@/shared/http/client'

import type { PageResult } from '@/shared/http/types'
import type { ApiAccessLogRow, ApiAccessPageQuery, ApiAccessStatistics } from '@/platform/support/monitor/api-access/types'

export function getApiAccessPage(params: ApiAccessPageQuery) {
  return get<PageResult<ApiAccessLogRow>>('/monitor/api-access/page', params)
}

export function getApiAccessStatistics(params?: {
  startDate?: string
  endDate?: string
  startTime?: string
  endTime?: string
}) {
  return get<ApiAccessStatistics>('/monitor/api-access/statistics', params)
}
