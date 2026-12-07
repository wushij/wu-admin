/** 子域领域类型（从上帝类型文件拆解） */

export interface OnlineUser {
  userId: number
  loginName?: string
  deptName?: string
  avatar?: string
  username?: string
  nickname?: string
  ipaddr?: string
  loginLocation?: string
  loginTime?: string
  browser?: string
  os?: string
}
