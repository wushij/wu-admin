/** 统一 API 响应结构（与后端 CommonResult 一致） */
export interface ApiResult<T = unknown> {
  code: number
  msg?: string
  message?: string
  data: T
}

export interface PageQuery {
  pageNo?: number
  pageSize?: number
}

export interface PageResult<T> {
  list: T[]
  total: number
}
