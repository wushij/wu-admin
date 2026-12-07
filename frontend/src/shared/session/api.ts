import { get, post } from '@/shared/http/request'
import type { AuthInfo, LoginForm, LoginResult } from '@/shared/http/types'

/**
 * 基础会话端点（登录 / 获取当前用户信息 / 登出）。
 *
 * <p>下沉到 shared/session 后，userStore 与 http 层不再依赖具体业务模块的 auth API，
 * 也为后续 shared 能力域内部（session → http）保持严格单向依赖。</p>
 */
export function login(data: LoginForm) {
  return post<LoginResult>('/auth/login', data)
}

export function getInfo() {
  return get<AuthInfo>('/auth/info')
}

export function logout() {
  return post<unknown>('/auth/logout')
}
