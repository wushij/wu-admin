/** 子域领域类型（从上帝类型文件拆解） */

export interface OperLogVO {
  id: number
  title?: string
  businessType?: number
  method?: string
  requestMethod?: string
  operName?: string
  operUrl?: string
  operIp?: string
  operParam?: string
  jsonResult?: string
  status?: number
  errorMsg?: string
  operTime?: string
  costTime?: number
}

export interface OperLogPageQuery {
  pageNo?: number
  pageSize?: number
  title?: string
  operName?: string
  status?: number | null
}
