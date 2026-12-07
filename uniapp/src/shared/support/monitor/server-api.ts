import { get } from '@/shared/http/client'
import type { ServerInfo } from './server-types'

export function getServerInfo() {
  return get<ServerInfo>('/monitor/server/info')
}
