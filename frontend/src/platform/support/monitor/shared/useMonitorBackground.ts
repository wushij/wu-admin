import { useUserStore } from '@/shared/session/user.store'
import { hasMonitorPerm } from '@/shared/session/hasMenuPerm'
import { APP_EVENTS, onAppEvent } from '@/shared/contracts/events'
import {
  onMonitorVisibilityChange,
  resetCacheMonitorBackground,
  startCacheMonitorBackground,
  stopCacheMonitorBackground,
} from '@/platform/support/monitor/cache/cacheMonitorChart'
import {
  onServerMonitorVisibilityChange,
  resetServerMonitorBackground,
  startServerMonitorBackground,
  stopServerMonitorBackground,
} from '@/platform/support/monitor/server/serverMonitorChart'

let visibilityBound = false

function handleVisibilityChange() {
  const hidden = document.hidden
  onMonitorVisibilityChange(hidden)
  onServerMonitorVisibilityChange(hidden)
}

export function isAdmin(userStore: ReturnType<typeof useUserStore>): boolean {
  const roles = userStore.userInfo.roles || []
  return roles.includes('admin') || roles.includes('super_admin')
}

function syncMonitorBackground(userStore: ReturnType<typeof useUserStore>) {
  // 仅超级管理员登录后自动启动全局后台轮询，普通用户进入监控页才按需采样
  if (!isAdmin(userStore)) {
    stopCacheMonitorBackground()
    stopServerMonitorBackground()
    return
  }

  const permissions = userStore.userInfo.permissions
  const menus = userStore.menus

  if (hasMonitorPerm(permissions, menus, 'monitor:cache:query')) {
    startCacheMonitorBackground()
  } else {
    stopCacheMonitorBackground()
  }

  if (hasMonitorPerm(permissions, menus, 'monitor:server:query')) {
    startServerMonitorBackground()
  } else {
    stopServerMonitorBackground()
  }
}

export function startMonitorBackground(userStore: ReturnType<typeof useUserStore>) {
  syncMonitorBackground(userStore)
  if (!visibilityBound) {
    document.addEventListener('visibilitychange', handleVisibilityChange)
    visibilityBound = true
  }
}

export function stopMonitorBackground() {
  stopCacheMonitorBackground()
  stopServerMonitorBackground()
  if (visibilityBound) {
    document.removeEventListener('visibilitychange', handleVisibilityChange)
    visibilityBound = false
  }
}

export function resetMonitorBackground() {
  stopMonitorBackground()
  resetCacheMonitorBackground()
  resetServerMonitorBackground()
}

// 订阅登出事件：监控后台轮询与可见性监听随登出自动停止（不再被 userStore 直接引用）
onAppEvent(APP_EVENTS.AUTH_LOGOUT, resetMonitorBackground)
