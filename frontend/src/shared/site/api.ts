import { get } from '@/shared/http/request'
import type { AuthPublicConfig } from './types'

export type { AuthPublicConfig }

/**
 * 站点公开配置端点（登录前即可访问，无需会话签名密钥）。
 *
 * <p>下沉到 shared/site 后，site store 与布局壳不再依赖 iam 的 auth API，
 * 消除 shared → iam 与 iam → config 的类型耦合。</p>
 */
export function getConfig() {
  return get<AuthPublicConfig>('/auth/config')
}
