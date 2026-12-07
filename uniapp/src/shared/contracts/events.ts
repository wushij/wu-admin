/**
 * 应用级事件总线（L0 纯契约）。
 *
 * 用于斩断 store 之间的双向依赖：
 * - `auth:login`：登录成功（由认证子域广播，组合根响应启动会话服务）
 * - `auth:logout`：登出/会话失效（由 userStore 广播，消息与监控各自订阅清理）
 */
export type AppEvent = 'auth:login' | 'auth:logout'

type AppEventHandler = () => void

const handlers = new Map<AppEvent, Set<AppEventHandler>>()

/** 订阅应用事件，返回注销函数 */
export function onAppEvent(event: AppEvent, handler: AppEventHandler): () => void {
  let set = handlers.get(event)
  if (!set) {
    set = new Set()
    handlers.set(event, set)
  }
  set.add(handler)
  return () => {
    set?.delete(handler)
  }
}

/** 广播应用事件（单个订阅者异常不影响其他订阅者） */
export function emitAppEvent(event: AppEvent): void {
  const set = handlers.get(event)
  if (!set) return
  for (const handler of [...set]) {
    try {
      handler()
    } catch (error) {
      console.error(`[events] ${event} 订阅者执行失败`, error)
    }
  }
}

/** 清空全部订阅（仅测试使用） */
export function clearAppEvents(): void {
  handlers.clear()
}
