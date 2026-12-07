import { get, del } from '@/shared/http/client'
import type { OnlineUser } from '@/platform/support/monitor/online/types'

export function getOnlineUserList() {
  return get<OnlineUser[]>('/monitor/online/list')
}

export function forceLogoutOnlineUser(userId: number) {
  return del(`/monitor/online/${userId}`)
}
