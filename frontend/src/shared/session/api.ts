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
  // 服务端会在登出处理中删除该 clientId 的会话密钥，响应阶段无法再加密；
  // 登出响应无敏感内容，跳过加密避免因密钥已删而拿到 500
  return post<unknown>('/auth/logout', undefined, { skipEncrypt: true })
}
