/**
 * 跨模块轻提示覆盖契约（L0 纯契约，零依赖）。
 *
 * 认证页挂载毛玻璃提示宿主时注册覆盖实现，卸载时注销；
 * 请求层与全局错误处理只依赖本契约，不反向依赖任何页面组件。
 */
export type ToastType = 'success' | 'warning' | 'error' | 'info'

export type ToastOverride = (message: string, type: ToastType, duration?: number) => boolean

let toastOverride: ToastOverride | null = null

/** 注册提示覆盖实现，返回注销函数（重复注册时后注册者生效） */
export function registerToastOverride(override: ToastOverride): () => void {
  toastOverride = override
  return () => {
    if (toastOverride === override) {
      toastOverride = null
    }
  }
}

/** 尝试通过覆盖实现展示提示；返回 true 表示已被接管 */
export function emitToast(message: string, type: ToastType = 'error', duration?: number): boolean {
  if (!message) return false
  if (toastOverride && toastOverride(message, type, duration)) {
    return true
  }
  return false
}

/** 当前是否存在提示覆盖实现（供测试与调试） */
export function hasToastOverride(): boolean {
  return toastOverride !== null
}
