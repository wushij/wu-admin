import type { AxiosError } from 'axios'
import { ElMessage } from 'element-plus'

interface ErrorBody {
  msg?: string
  message?: string
}

/** 标记拦截器已展示 Toast，避免页面 catch 重复弹窗 */
export const ERROR_TOAST_SHOWN = '__toastShown'

/** 从 axios / 普通 Error 中提取可读错误信息 */
export function getErrorMessage(error: unknown): string | undefined {
  if (!error || typeof error !== 'object') return undefined

  if ('response' in error) {
    const ax = error as AxiosError<ErrorBody>
    return ax.response?.data?.msg || ax.response?.data?.message
  }

  if ('message' in error && typeof (error as Error).message === 'string') {
    return (error as Error).message
  }

  return undefined
}

/** 拦截器展示 Toast 后标记，供页面 catch 判断是否重复提示 */
export function markErrorToastShown(error: unknown): void {
  if (error && typeof error === 'object') {
    ;(error as Record<string, unknown>)[ERROR_TOAST_SHOWN] = true
  }
}

export function isErrorToastShown(error: unknown): boolean {
  return !!(error && typeof error === 'object'
    && (error as Record<string, unknown>)[ERROR_TOAST_SHOWN])
}

/**
 * 提示「不经过网络层」的本地错误（如口令加密失败、安全公钥未就绪）。
 *
 * <p>两类错误必须跳过，否则会出现重复弹窗：</p>
 * <ul>
 *   <li>网络错误：已由响应拦截器统一 toast 并打标记；</li>
 *   <li>已展示过的错误：业务错误（如「原密码错误」）由拦截器用普通 Error 抛出并打了
 *       {@code __toastShown} 标记，页面 catch 再调用本方法就会弹第二次。</li>
 * </ul>
 */
export function toastLocalError(error: unknown, fallback = '操作失败'): void {
  if (!(error instanceof Error) || !error.message) {
    return
  }
  if (isErrorToastShown(error)) {
    return
  }
  if ('response' in error || 'config' in error) {
    return
  }
  ElMessage.error(error.message || fallback)
}
