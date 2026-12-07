/**
 * 应用内跨模块事件总线。
 *
 * <p>用于替代 Pinia store 之间的直接互相引用（如 userStore ↔ messageStore、
 * userStore ↔ useMonitorBackground）。事件只承载「已发生的事实」，订阅方各自完成清理，
 * 依赖方向始终单向，避免初始化死循环。</p>
 */

/** 应用事件名常量 */
export const APP_EVENTS = {
  /** 用户登出（主动退出或 401 会话失效）：各模块清理自身运行时状态 */
  AUTH_LOGOUT: 'auth:logout',
} as const

export type AppEventName = (typeof APP_EVENTS)[keyof typeof APP_EVENTS]

type AppEventHandler = () => void

const handlers = new Map<string, Set<AppEventHandler>>()

/**
 * 订阅应用事件。
 *
 * @returns 取消订阅函数（组件/store 销毁时调用，防止重复注册）
 */
export function onAppEvent(event: AppEventName, handler: AppEventHandler): () => void {
  const bucket = handlers.get(event) ?? new Set<AppEventHandler>()
  bucket.add(handler)
  handlers.set(event, bucket)
  return () => {
    bucket.delete(handler)
  }
}

/** 广播应用事件；单个订阅者异常不影响其他订阅者 */
export function emitAppEvent(event: AppEventName): void {
  for (const handler of handlers.get(event) ?? []) {
    try {
      handler()
    } catch (error) {
      console.error(`[事件总线] ${event} 订阅者执行失败:`, error)
    }
  }
}

/** 清空全部订阅（仅测试使用） */
export function resetAppEvents(): void {
  handlers.clear()
}
