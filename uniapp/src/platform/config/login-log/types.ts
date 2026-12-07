/** 子域领域类型（从上帝类型文件拆解） */

export interface LoginLogVO {
  id: number
  username?: string
  ipaddr?: string
  loginLocation?: string
  status?: number
  msg?: string
  loginTime?: string
  browser?: string
  os?: string
}

export interface LoginLogPageQuery {
  pageNo?: number
  pageSize?: number
  username?: string
  ipaddr?: string
  status?: number | null
}
