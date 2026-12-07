import { get } from '@/shared/http/client'
import type { AuthPublicConfig } from '@/shared/site/types'

/** 公开站点/登录/注册/安全配置（无需登录） */
export function getConfig() {
  return get<AuthPublicConfig>('/auth/config')
}
