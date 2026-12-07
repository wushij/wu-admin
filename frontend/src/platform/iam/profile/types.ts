import type { PageQuery, PageResult } from '@/shared/http/types'

/**
 * 个人中心登录日志项（只读视图模型）。
 *
 * <p>独立定义而非复用 config/login-log 的 LoginLogVO，避免 iam/profile 与 config/login-log
 * 之间产生跨上下文类型耦合；字段与后端个人中心登录日志接口保持一致。</p>
 */
export interface ProfileLoginLogItem {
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

/** 个人中心资料（/auth/profile） */
export interface UserProfile {
  userId: number
  username: string
  nickname?: string
  mobile?: string
  email?: string
  avatar?: string
  status?: number
  deptId?: number
  deptName?: string
  roleIds?: number[]
  roleNames?: string[]
  roleCodes?: string[]
  postIds?: number[]
  postNames?: string[]
  createTime?: string
  updateTime?: string
  lastLoginTime?: string
  lastLoginIp?: string
  lastLoginLocation?: string
  minPasswordLength?: number
}

export interface ProfileUpdateDTO {
  nickname?: string
  email?: string
  avatar?: string
}

export interface ProfileMobileBindSmsCodeDTO {
  mobile: string
  uuid: string
  code: string
}

export interface ProfileMobileBindDTO {
  mobile: string
  smsCode: string
}

export interface ChangePasswordDTO {
  oldPassword: string
  newPassword: string
  confirmPassword: string
}

export interface ProfilePasswordSmsResetDTO {
  smsCode: string
  newPassword: string
  confirmPassword: string
}

export type ProfileLoginLogQuery = PageQuery

export type ProfileLoginLogPage = PageResult<ProfileLoginLogItem>
