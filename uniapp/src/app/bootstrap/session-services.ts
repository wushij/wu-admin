import { useMessageStore } from '@/platform/messaging'
import { preloadDicts, COMMON_DICT_TYPES } from '@/platform/iam'
import { startMonitorBackground, stopMonitorBackground } from '@/platform/support'
import { onAppEvent } from '@/shared/contracts/events'

/** 登录 / 冷启动后初始化消息服务、字典预热与监控后台轮询 */
export function startSessionServices() {
  const messageStore = useMessageStore()
  messageStore.initWebSocket()
  preloadDicts([...COMMON_DICT_TYPES]).catch(() => {})
  startMonitorBackground()
}

export function stopSessionServices() {
  useMessageStore().destroyWebSocket()
  stopMonitorBackground()
}

let registered = false

/**
 * 组合根响应登录成功事件，启动会话服务。
 * 认证子域只广播事件，不反向依赖组合根（消除 iam → app 反向边）。
 */
export function registerSessionServiceEvents(): void {
  if (registered) return
  registered = true
  onAppEvent('auth:login', () => {
    startSessionServices()
  })
}
