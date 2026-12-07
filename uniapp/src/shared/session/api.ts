import { get, post } from '@/shared/http/client'

import type { AuthInfo, LoginForm, LoginResult } from '@/shared/session/types'

/** 登录（登录前可能残留过期会话密钥，跳过 SM4 报文加密） */
export function login(data: LoginForm) {
  return post<LoginResult>('/auth/login', data, { skipEncrypt: true })
}

/** 获取当前登录用户信息与菜单权限 */
export function getInfo() {
  return get<AuthInfo>('/auth/info')
}

/** 登出（服务端注销会话） */
export function logout() {
  return post<unknown>('/auth/logout')
}

