/** 子域领域类型（从上帝类型文件拆解） */

export interface ApiAccessLogRow {
  id?: number
  userId?: number
  username?: string
  apiPath?: string
  method?: string
  success?: number
  statusCode?: number
  startTime?: string
  createTime?: string
  costTime?: number
  ip?: string
}

export interface ApiAccessPageQuery {
  pageNo?: number
  pageSize?: number
  userId?: number | null
  apiPath?: string
  method?: string | null
  success?: number | null
  startTime?: string
  endTime?: string
}

export interface ApiAccessStatistics {
  totalCount?: number
  successCount?: number
  failCount?: number
  dailyStats?: Record<string, ApiAccessDailyStat>
  topPaths?: Array<{ apiPath?: string; count?: number }>
  topUsers?: Array<{ userId: number; username?: string; count?: number }>
  methodCount?: Record<string, number>
}

export interface ApiAccessDailyStat {
  total?: number
  success?: number
  fail?: number
}
