
import type { ApiResult } from '@/shared/http/types'
import { emitToast } from '@/shared/contracts/toast'

/** 从 luch-request 4 的 raw / errMsg 中提取原始平台错误信息 */
function extractRawErrMsg(raw: unknown): string | null {
  if (!raw) return null
  if (typeof raw === 'string') return raw.trim() || null
  if (typeof raw === 'object') {
    const record = raw as { errMsg?: unknown; message?: unknown }
    if (typeof record.errMsg === 'string' && record.errMsg.trim()) return record.errMsg.trim()
    if (typeof record.message === 'string' && record.message.trim()) return record.message.trim()
  }
  return null
}

/** 将 uni.request 的原始失败信息映射为中文；非网络失败返回 null */
function normalizeRequestFailMessage(raw: string): string | null {
  const text = raw.trim()
  if (!/^request:fail/i.test(text)) return null
  if (/abort|cancel|interrupted/i.test(text)) return '请求已取消'
  if (/timeout/i.test(text)) return '请求超时，请稍后重试'
  return '网络连接失败，请稍后重试'
}

/** 框架或第三方库抛出的英文运行时错误，统一收敛成中文，避免直接弹给用户 */
function normalizeRuntimeErrorMessage(text: string): string | null {
  if (/is not supported in (the )?current runtime/i.test(text)) return '当前环境不支持该操作'
  if (/^uni API is not available/i.test(text)) return '当前环境不支持该操作'
  return null
}

export function extractApiErrorMessage(source: unknown, fallback = '操作失败'): string {
  if (!source) return fallback
  if (typeof source === 'string') {
    return (
      normalizeRuntimeErrorMessage(source) ??
      normalizeRequestFailMessage(source) ??
      (source.trim() || fallback)
    )
  }

  const err = source as {
    data?: ApiResult
    statusCode?: number
    errMsg?: string
    message?: string
    msg?: string
    code?: string
    raw?: unknown
    response?: { data?: ApiResult; statusCode?: number }
  }

  // luch-request 4：失败响应体挂在 error.response.data
  const responseBody = err.response?.data
  const responseMessage = responseBody?.message || responseBody?.msg
  if (responseMessage) return responseMessage

  const body = err.data
  const bodyMessage = body?.message || body?.msg
  if (bodyMessage) return bodyMessage

  // 优先用平台原始 errMsg 做中文映射，避免把 "request:fail timeout" 直接抛给用户
  const rawErrMsg = extractRawErrMsg(err.raw) || err.errMsg
  if (rawErrMsg) {
    const normalized = normalizeRequestFailMessage(rawErrMsg)
    if (normalized) return normalized
    if (err.code !== 'ERR_CANCELED') return rawErrMsg
  }

  // luch-request 4：网络类错误统一中文兜底
  if (err.code === 'ERR_NETWORK') return '网络连接失败，请稍后重试'
  if (err.code === 'ERR_CANCELED') return '请求已取消'

  // HTTP 状态类失败优先按状态码映射，避免暴露 "Request failed with status code 502"
  const statusCode = err.response?.statusCode ?? err.statusCode
  if (err.code === 'ERR_BAD_STATUS' && statusCode !== undefined) {
    if (statusCode === 401) return '登录已过期，请重新登录'
    if (statusCode === 403) return '权限不足'
    if (statusCode === 500) return '服务器内部错误，请稍后重试'
    if (statusCode === 502 || statusCode === 503) return '服务暂时不可用，请稍后重试'
    if (statusCode === 504) return '请求超时，请稍后重试'
    return '请求失败，请稍后重试'
  }

  // 业务提示或运行时错误保留原始 message
  if (err.message) return normalizeRuntimeErrorMessage(err.message) ?? err.message
  if (err.msg) return err.msg

  if (statusCode === 500) return '服务器内部错误，请稍后重试'
  if (statusCode === 502 || statusCode === 503) return '服务暂时不可用，请稍后重试'
  if (statusCode === 504) return '请求超时，请稍后重试'

  return fallback
}

/** H5/小程序切后台时，进行中的请求常被 abort，不应弹全局错误 */
export function isBenignRequestError(source: unknown): boolean {
  if (!source) return false

  const err = source as {
    code?: string
    errMsg?: string
    message?: string
    raw?: unknown
  }

  // luch-request 4：取消统一为 ERR_CANCELED，message 为 "Request canceled"，不再含 request:fail
  if (err.code === 'ERR_CANCELED') return true

  const candidates = [err.errMsg, err.message, extractRawErrMsg(err.raw)]
  const raw = candidates
    .filter((value): value is string => typeof value === 'string' && value.trim() !== '')
    .join(' ')
    .toLowerCase()
  if (!raw) return false

  return (
    raw.includes('request:fail') &&
    (raw.includes('abort') || raw.includes('cancel') || raw.includes('interrupted'))
  )
}

/** 平台运行时常见良性异常（关闭已断开的 socket、滚动空节点等），不应打扰用户 */
export function isBenignUniRuntimeError(source: unknown): boolean {
  if (isBenignRequestError(source)) return true
  const msg = extractApiErrorMessage(source, '')
  if (/closeSocket:fail/i.test(msg) && /not connected/i.test(msg)) return true
  if (msg.includes('scrollTop') && msg.toLowerCase().includes('null')) return true
  if (msg.includes('navigateBack:fail') && msg.includes('onBackPress')) return true
  if (msg.includes('Maximum call stack size exceeded')) return true
  if (msg.includes('Stack overflow')) return true
  return false
}


let lastGlobalErrorToastAt = 0

/** 统一错误提示：认证页宿主挂载时走 L0 toast 契约，否则回退原生 Toast */
export function showGlobalErrorToast(message: string): void {
  const text = message.trim()
  if (!text) return

  const now = Date.now()
  if (now - lastGlobalErrorToastAt < 1200) return
  lastGlobalErrorToastAt = now

  if (emitToast(text, 'error', 2600)) return
  uni.showToast({ title: text, icon: 'none', duration: 2600 })
}

/** 标记该错误已展示过提示，避免 unhandledrejection 重复弹窗 */
export function markErrorToastShown(error: Error): void {
  ;(error as Error & { __toastShown?: boolean }).__toastShown = true
}

/**
 * 判断该错误是否已经展示过提示。
 *
 * <p>业务错误由拦截器统一 toast 并用普通 Error 抛出（不带 response/config），
 * 页面 catch 若不做这个判断就会把同一个错误再弹一次。</p>
 */
export function isErrorToastShown(error: unknown): boolean {
  return !!(error && typeof error === 'object'
    && (error as { __toastShown?: boolean }).__toastShown)
}

/**
 * 提示「不经过网络层」的本地错误（如口令加密失败、安全公钥未就绪）。
 *
 * <p>两类错误必须跳过，否则会出现重复弹窗：</p>
 * <ul>
 *   <li>网络错误：已由 http 层统一 toast 并打标记；</li>
 *   <li>已展示过的错误：业务错误（如「验证码错误」）由拦截器用普通 Error 抛出并打了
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
  const maybeHttp = error as { response?: unknown; config?: unknown }
  if (maybeHttp.response || maybeHttp.config) {
    return
  }
  uni.showToast({ title: error.message || fallback, icon: 'none' })
}
