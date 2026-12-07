import { useUserStore } from '@/shared/session/user.store'
import { onAppEvent } from '@/shared/contracts/events'
import {
  onCacheMonitorVisibilityChange,
  resetCacheMonitorBackground,
  startCacheMonitorBackground,
  stopCacheMonitorBackground,
} from '@/shared/support/monitor/cacheMonitorChart'
import {
  onServerMonitorVisibilityChange,
  resetServerMonitorBackground,
  startServerMonitorBackground,
  stopServerMonitorBackground,
} from '@/shared/support/monitor/serverMonitorChart'

export function isMonitorAdmin(): boolean {
  const userStore = useUserStore()
  const roles = userStore.userInfo.roles || []
  return roles.includes('admin') || roles.includes('super_admin')
}

function syncMonitorBackground() {
  const userStore = useUserStore()
  const roles = userStore.userInfo.roles || []

  // 仅超级管理员登录后自动启动全局后台轮询，普通用户进入监控页才按需采样
  if (!roles.includes('admin') && !roles.includes('super_admin')) {
    stopCacheMonitorBackground()
    stopServerMonitorBackground()
    return
  }

  if (userStore.hasPermission('monitor:cache:query')) {
    startCacheMonitorBackground()
  } else {
    stopCacheMonitorBackground()
  }

  if (userStore.hasPermission('monitor:server:query')) {
    startServerMonitorBackground()
  } else {
    stopServerMonitorBackground()
  }
}

let offAuthLogout: (() => void) | null = null

/** 订阅登出事件：由 userStore 广播，避免 userStore ↔ useMonitorBackground 双向依赖 */
function ensureAuthSubscription() {
  if (offAuthLogout) return
  offAuthLogout = onAppEvent('auth:logout', () => resetMonitorBackground())
}

export function startMonitorBackground() {
  ensureAuthSubscription()
  syncMonitorBackground()
}

export function stopMonitorBackground() {
  stopCacheMonitorBackground()
  stopServerMonitorBackground()
}

export function resetMonitorBackground() {
  stopMonitorBackground()
  resetCacheMonitorBackground()
  resetServerMonitorBackground()
}

export function onMonitorAppShow() {
  onCacheMonitorVisibilityChange(false)
  onServerMonitorVisibilityChange(false)
}

export function onMonitorAppHide() {
  onCacheMonitorVisibilityChange(true)
  onServerMonitorVisibilityChange(true)
}
