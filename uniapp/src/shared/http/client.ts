import { createLuchRequest } from 'luch-request'
import { ROUTES } from '@/shared/contracts/routes'
import type { ApiResult } from '@/shared/http/types'
import type { RequestConfig, LuchRequestInstance } from 'luch-request'

import { isApiSuccessCode } from '@/shared/http/api-response'
import { getToken, removeToken } from '@/shared/security/token'
import { REQUEST_TIMEOUT } from '@/shared/http/constants'
import {
  extractApiErrorMessage,
  isBenignRequestError,
  markErrorToastShown,
  showGlobalErrorToast,
} from '@/shared/http/error'
import { emitToast } from '@/shared/contracts/toast'
import { resolveApiBaseUrl } from '@/shared/http/api-base'
import { generateNonce, getTimestamp, encryptSm4, decryptSm4, signHmacSm3 } from '@/shared/security/crypto'
import {
  getSecurityConfig,
  getClientId,
  requestSessionSignKey,
  clearSignKeys,
  isSessionAuthFailureError,
  type ClientSecurityConfig,
  type SessionSignPayload,
} from '@/shared/security/security-config'
import {
  ENVELOPE_HEADER,
  KEY_VERSION_HEADER,
  SM2_ENVELOPE_PROTOCOL,
  createSealedRequest,
  decryptSealedResponse,
  type SealedRequest,
  type Sm2PublicKeyInfo,
} from '@/shared/security/sm2-envelope'

/** 携带模式 B 信封上下文的请求配置 */
type EnvelopeCarrier = Record<string, unknown> & { _sm2Sealed?: SealedRequest }

/** 业务扩展请求配置（luch-request 基础配置 + 项目自定义开关） */
export type HttpRequestConfig = RequestConfig<unknown> & {
  /** 跳过鉴权（公开接口） */
  skipAuth?: boolean
  /** 跳过报文加密 */
  skipEncrypt?: boolean
  /** 静默 403（不弹权限提示） */
  silent403?: boolean
  /** 原始请求体（签名重试时还原） */
  _rawBody?: unknown
  /** 是否已完成签名密钥重试 */
  _isRetrySign?: boolean
  /** 是否已完成 SM2 公钥失效重试 */
  _isRetrySm2Key?: boolean
  /** 是否已完成风控滑块挑战重试 */
  _isRetryRiskChallenge?: boolean
  /** 本次请求的 SM2 信封上下文 */
  _sm2Sealed?: SealedRequest
}

/** luch-request 快捷方法第二/第三参数类型 */
type RequestMethodConfigArg = Parameters<LuchRequestInstance['get']>[1]

/** 响应拦截器读取的最小响应结构 */
type HttpResponseLike = {
  data: unknown
  statusCode?: number
  config?: HttpRequestConfig
  header?: Record<string, string | number | boolean | null | undefined>
}

/** 请求层装配回调（组合根注入，避免 http 反向依赖 store / router） */
export interface HttpHooks {
  /** 会话失效（401）时的统一处理：清理会话并跳转登录页 */
  onUnauthorized?: () => void
  /** 风控挑战（403 + X-Risk-Challenge: slide）时的滑块验证回调，返回票据或 null（用户取消） */
  onRiskChallenge?: () => Promise<string | null>
}

let httpHooks: HttpHooks = {}

/** 在 app/bootstrap 装配请求层回调 */
export function configureHttp(hooks: HttpHooks): void {
  httpHooks = { ...httpHooks, ...hooks }
}

/**
 * 需要走 SM2 数字信封的高危路径（与 PC 端保持一致）。
 *
 * 路径必须与后端 Controller 真实映射逐一对应，否则该接口会静默退回模式 A，
 * 失去「每请求一次性密钥」的保护。
 */
const ENVELOPE_PATHS = [
  // ---- 登录 / 注册 / 找回密码 ----
  '/auth/login',
  '/auth/register',
  '/auth/forgot-password/reset',
  // ---- 验证码下发（含手机号/邮箱，需防枚举与防重放）----
  '/auth/sms-code',
  '/auth/email-code',
  '/auth/forgot-password/sms-code',
  // ---- 个人资料：改密与改绑手机/邮箱 ----
  '/auth/profile/password',
  '/auth/profile/password/sms-reset',
  '/auth/profile/password/email-reset',
  '/auth/profile/mobile',
  '/auth/profile/email',
  // 绑定/改密前先发验证码的接口，请求体同样携带手机号或邮箱，
  // 与 PC 端保持一致，避免退回会话密钥模式失去每请求一次性密钥保护。
  '/auth/profile/mobile/sms-code',
  '/auth/profile/email/code',
  '/auth/profile/password/sms-code',
  '/auth/profile/password/email-code',
  // ---- 支付与高危配置凭据 / 账号敏感口令写操作：防窃取及降级篡改 ----
  '/system/user/create',
  '/system/user/reset-password',
  '/system/config-group/payment',
  '/system/config-group/test-payment',
  '/system/config-group/storage',
  '/system/config-group/test-storage',
  '/system/config-group/sms',
  '/system/config-group/test-sms',
  '/system/config-group/email',
  '/system/config-group/test-email',
  '/system/config-group/file',
  '/system/config-group/thirdParty',
  '/system/config-group/ai',
  '/system/config-group/security',
  '/system/config-group/web-search/tavily-usage',
  '/system/config-group/web-search/test-custom',
]

/** 动态路径的高危资金操作接口（如退款、退款重试），强制走 SM2 数字信封 */
const ENVELOPE_PATTERNS = [
  /^\/pay\/order\/[^/]+\/refund$/,
  /^\/pay\/refund\/[^/]+\/retry$/,
]

/** 判断是否应使用模式 B 信封 */
function shouldUseEnvelope(url?: string, method?: string): boolean {
  if (!url) return false
  const upperMethod = (method || 'GET').toUpperCase()
  if (upperMethod !== 'POST' && upperMethod !== 'PUT' && upperMethod !== 'PATCH') {
    return false
  }
  let path = url.split('?')[0]
  if (path.startsWith('/api/')) {
    path = path.substring(4)
  } else if (!path.startsWith('/')) {
    path = '/' + path
  }
  return (
    ENVELOPE_PATHS.some((p) => path === p || path.endsWith(p))
    || ENVELOPE_PATTERNS.some((pattern) => pattern.test(path))
  )
}

/** 按 RFC 3986 编码查询参数（空格编码为 %20 而非 +），保证发包 URL 与签名口径逐字节一致 */
function serializeQueryParams(params?: unknown): string {
  if (!params || typeof params !== 'object') return ''
  const queryParts: string[] = []
  for (const [key, val] of Object.entries(params as Record<string, unknown>)) {
    if (val === undefined || val === null) continue
    if (Array.isArray(val)) {
      for (const item of val) {
        if (item !== undefined && item !== null) {
          queryParts.push(`${encodeURIComponent(key)}=${encodeURIComponent(String(item))}`)
        }
      }
    } else {
      queryParts.push(`${encodeURIComponent(key)}=${encodeURIComponent(String(val))}`)
    }
  }
  return queryParts.join('&')
}

/** 构建参与签名与信封 AAD 的完整路径 */
function buildSignedPath(config: HttpRequestConfig): string {
  let fullPath = config.url || ''
  if (fullPath.startsWith('/api/')) {
    fullPath = fullPath.substring(4)
  } else if (!fullPath.startsWith('/')) {
    fullPath = '/' + fullPath
  }
  const qs = serializeQueryParams(config.params)
  if (qs) {
    fullPath += (fullPath.includes('?') ? '&' : '?') + qs
  }
  try {
    fullPath = decodeURIComponent(fullPath)
  } catch {
    /* 保留原始编码 */
  }
  return fullPath
}

/** SM2 公钥缓存与单例请求 */
let sm2KeyCache: Sm2PublicKeyInfo | null = null
let sm2KeyPromise: Promise<Sm2PublicKeyInfo | null> | null = null

/**
 * 请求拦截器阶段抛出的本地安全错误。
 *
 * <p>这类错误没有 response，message 本身就是给用户看的提示；
 * 响应错误拦截器必须原样透传，不能被兜底逻辑覆写成「网络异常」。</p>
 */
class LocalSecurityError extends Error {
  readonly isLocalSecurityError = true
}

/**
 * 获取并缓存 SM2 公钥（公钥不敏感，可公开）。
 *
 * <p><b>异常必须向上抛：</b>此前网络错误被吞成 null，调用方据此降级到会话密钥模式。
 * 现在只有「服务端明确返回未启用」才返回 null，请求失败一律抛出，
 * 由 {@link trySealWithEnvelope} 中止高危请求。</p>
 *
 * @returns 公钥信息；服务端明确未启用时返回 null
 * @throws 请求失败时抛出
 */
async function ensureSm2PublicKey(): Promise<Sm2PublicKeyInfo | null> {
  if (sm2KeyCache) {
    return sm2KeyCache
  }
  if (sm2KeyPromise) {
    return sm2KeyPromise
  }
  sm2KeyPromise = (async () => {
    try {
      const res = (await http.get('/auth/sm2-public-key', {
        skipAuth: true,
        skipEncrypt: true,
      } as unknown as RequestMethodConfigArg)) as unknown as {
        data?: Sm2PublicKeyInfo
      } & Partial<Sm2PublicKeyInfo>
      const payload = res?.data ?? res
      if (payload && payload.enabled) {
        sm2KeyCache = payload as Sm2PublicKeyInfo
        return sm2KeyCache
      }
      return null
    } finally {
      sm2KeyPromise = null
    }
  })()
  return sm2KeyPromise
}

/** 清空公钥缓存（密钥轮换后调用） */
export function clearSm2PublicKeyCache(): void {
  sm2KeyCache = null
  sm2KeyPromise = null
}

/**
 * 尝试用模式 B 信封加密请求体。
 *
 * <p><b>降级边界：</b>只有「服务端明确返回未启用模式 B」才返回 null 交给调用方降级；
 * 拿不到公钥（网络故障或被中间人阻断）与加密失败都会抛错中止请求，
 * 否则攻击者只要阻断公钥接口，就能把登录等请求逼进密钥明文下发的会话密钥通道。</p>
 *
 * @throws LocalSecurityError 公钥不可获取或信封加密失败
 */
async function trySealWithEnvelope(
  config: HttpRequestConfig,
  timestamp: string,
  nonce: string,
): Promise<SealedRequest | null> {
  let keyInfo: Sm2PublicKeyInfo | null
  try {
    keyInfo = await ensureSm2PublicKey()
  } catch (err) {
    console.error('[SM2 信封] 移动端获取公钥失败，已中止高危请求:', err)
    throw new LocalSecurityError('无法获取安全公钥，已中止本次请求。请检查网络后重试', { cause: err })
  }
  if (!keyInfo || !keyInfo.enabled || !keyInfo.publicKey) {
    // 服务端明确未启用模式 B：属于合法配置状态，允许退回会话密钥模式
    return null
  }
  try {
    const plainStr =
      config.data === undefined || config.data === null
        ? '{}'
        : typeof config.data === 'string'
          ? config.data
          : JSON.stringify(config.data)
    return createSealedRequest({
      method: config.method || 'POST',
      signedPath: buildSignedPath(config),
      plainJson: plainStr,
      publicKeyHex: keyInfo.publicKey,
      keyVersion: keyInfo.keyVersion,
      timestamp: Number(timestamp),
      nonce,
    })
  } catch (err) {
    console.error('[SM2 信封] 移动端加密失败，已中止高危请求:', err)
    throw new LocalSecurityError('请求加密失败，已中止本次提交。请重试', { cause: err })
  }
}

/**
 * 为请求附加 HMAC-SM3 签名。
 *
 * <p>签名对象是「最终发出的请求体」——模式 B/A 加密后即为密文体，
 * 与后端验签口径保持一致。</p>
 */
function applySignature(config: HttpRequestConfig, timestamp: string, nonce: string, secConfig: ClientSecurityConfig): void {
  if (!secConfig.sm3SignKey) {
    return
  }
  const isFormData = typeof FormData !== 'undefined' && config.data instanceof FormData
  let bodyStr = ''
  if (config.data && !isFormData) {
    bodyStr = typeof config.data === 'string' ? config.data : JSON.stringify(config.data)
    bodyStr = bodyStr.trim()
    if (bodyStr.startsWith('"') && bodyStr.endsWith('"') && bodyStr.length > 2) {
      bodyStr = bodyStr.substring(1, bodyStr.length - 1)
    }
  }
  const fullPath = buildSignedPath(config)
  const signContent = `${(config.method || 'GET').toUpperCase()}\n${fullPath}\n${timestamp}\n${nonce}\n${bodyStr}`
  const signature = signHmacSm3(signContent, secConfig.sm3SignKey || '')
  if (signature) {
    config.header = { ...config.header, 'X-Signature': signature }
  }
}

const SECURITY_HEADER_NAMES = [
  'X-Encrypted',
  'X-Encrypted-Payload',
  'X-Accept-Encrypted',
  'X-Signature',
  'X-Timestamp',
  'X-Nonce',
  'X-Slider-Ticket',
  ENVELOPE_HEADER,
  KEY_VERSION_HEADER,
]

/** 重试前清理旧加密/签名/信封头及信封上下文，防止服务端开关切换后残留旧头 */
function stripSecurityHeaders(config: HttpRequestConfig): void {
  if (config.header) {
    const nextHeader = { ...config.header }
    for (const name of SECURITY_HEADER_NAMES) {
      delete nextHeader[name]
      delete nextHeader[name.toLowerCase()]
    }
    config.header = nextHeader
  }
  delete config._sm2Sealed
}

/** 大小写不敏感判断响应头是否包含 X-Sm2-Key-Expired: 1 */
function hasSm2KeyExpiredHeader(
  header: Record<string, string | number | boolean | null | undefined> | undefined,
): boolean {
  if (!header) return false
  for (const [k, v] of Object.entries(header)) {
    if (k.toLowerCase() === 'x-sm2-key-expired') {
      return String(v ?? '') === '1'
    }
  }
  return false
}

/** 大小写不敏感判断响应头是否要求完成滑块风控挑战（X-Risk-Challenge: slide） */
function hasRiskChallengeHeader(
  header: Record<string, string | number | boolean | null | undefined> | undefined,
): boolean {
  if (!header) return false
  for (const [k, v] of Object.entries(header)) {
    if (k.toLowerCase() === 'x-risk-challenge') {
      return String(v ?? '').toLowerCase() === 'slide'
    }
  }
  return false
}

function isSignKeyExpiredMessage(text?: string): boolean {
  if (!text) return false
  return (
    text.includes('签名密钥') ||
    text.includes('加密会话密钥') ||
    text.includes('签名验证失败') ||
    text.includes('X-Signature')
  )
}

/** 并发 403 只协商一次新密钥，避免互相 clearSignKeys 把 Redis 密钥冲掉 */
let signKeyRetryLock: Promise<void> | null = null

async function retryUniappRequestWithNewSignKey(config: HttpRequestConfig): Promise<unknown> {
  config._isRetrySign = true
  if (!signKeyRetryLock) {
    signKeyRetryLock = (async () => {
      clearSignKeys()
      await requestSessionSignKey(http)
    })().finally(() => {
      signKeyRetryLock = null
    })
  }
  try {
    await signKeyRetryLock
    stripSecurityHeaders(config)
    if (config._rawBody !== undefined) {
      config.data = config._rawBody
    }
    return http.request(config)
  } catch (err) {
    return Promise.reject(err)
  }
}

/** SM2 公钥版本失效或开关切换时，清空公钥缓存并自动重发一次原请求 */
function retryUniappRequestWithFreshSm2Key(config: HttpRequestConfig): Promise<unknown> {
  config._isRetrySm2Key = true
  clearSm2PublicKeyCache()
  stripSecurityHeaders(config)
  if (config._rawBody !== undefined) {
    config.data = config._rawBody
  }
  return http.request(config)
}

/** 风控滑块挑战触发时：调用宿主挑战回调获取票据后携带 X-Slider-Ticket 重放原请求 */
async function handleUniappRiskChallenge(
  config: HttpRequestConfig | undefined,
  fallbackMessage?: string,
): Promise<unknown> {
  if (config && !config._isRetryRiskChallenge && httpHooks.onRiskChallenge) {
    const ticket = await httpHooks.onRiskChallenge()
    if (!ticket) {
      const cancelErr = new Error('已取消安全验证')
      markErrorToastShown(cancelErr)
      return Promise.reject(cancelErr)
    }
    config._isRetryRiskChallenge = true
    stripSecurityHeaders(config)
    config.header = { ...config.header, 'X-Slider-Ticket': ticket }
    if (config._rawBody !== undefined) {
      config.data = config._rawBody
    }
    return http.request(config)
  }
  const challengeMsg = fallbackMessage || '当前操作触发安全风控验证，请稍后重试'
  showToastOnce(challengeMsg)
  const challengeErr = new Error(challengeMsg)
  markErrorToastShown(challengeErr)
  return Promise.reject(challengeErr)
}

const BASE_URL = resolveApiBaseUrl()

const AUTH_PUBLIC_SUFFIXES = [
  '/auth/login',
  '/auth/register',
  '/auth/captcha',
  '/auth/config',
  '/auth/sm2-public-key',
  '/auth/sms-code',
  '/auth/sms-code/verify',
  '/auth/email-code',
  '/auth/forgot-password/check',
  '/auth/forgot-password/sms-code',
  '/auth/forgot-password/reset',
  '/auth/slider-challenge',
  '/auth/slider-verify',
  '/auth/session-sign-init',
]

function isAuthPublicUrl(url?: string): boolean {
  if (!url) return false
  const path = url.split('?')[0]
  return AUTH_PUBLIC_SUFFIXES.some((suffix) => path === suffix || path.endsWith(suffix))
}

function emitHttpToast(message: string, type: 'warning' | 'error' | 'info' = 'error') {
  // 认证页宿主已挂载时由 L0 toast 契约接管，否则回退原生 Toast
  if (emitToast(message, type)) return
  uni.showToast({ title: message, icon: 'none' })
}

let lastForbiddenToastAt = 0

function showForbiddenOnce(message: string) {
  const now = Date.now()
  if (now - lastForbiddenToastAt < 2000) return
  lastForbiddenToastAt = now
  emitHttpToast(message, 'warning')
}

/** 同一类提示在短时间窗口内只展示一次，避免并发请求把页面刷出多条重复 Toast */
const TOAST_DEDUPE_WINDOW_MS = 3000
const recentToastAt = new Map<string, number>()

function showToastOnce(message: string) {
  const now = Date.now()
  const last = recentToastAt.get(message)
  if (last != null && now - last < TOAST_DEDUPE_WINDOW_MS) return
  if (recentToastAt.size > 50) {
    for (const [item, at] of recentToastAt) {
      if (now - at >= TOAST_DEDUPE_WINDOW_MS) recentToastAt.delete(item)
    }
  }
  recentToastAt.set(message, now)
  emitHttpToast(message, 'error')
}

/** 并发请求同时收到 401 时，只清理一次会话、只跳转一次登录页 */
let lastSessionClearAt = 0
function clearSessionAndRedirectLogin() {
  const now = Date.now()
  if (now - lastSessionClearAt < 2000) return
  lastSessionClearAt = now
  // 会话失效时必须清空内存中的 SM4/SM3 会话密钥：
  // 否则残留的旧密钥会继续用于加密登录请求，而登录接口会在服务端轮换密钥，
  // 导致登录响应无法用旧密钥解密（GCM Tag 校验失败）。
  clearSignKeys()
  removeToken()
  if (httpHooks.onUnauthorized) {
    httpHooks.onUnauthorized()
    return
  }
  uni.reLaunch({ url: ROUTES.AUTH.LOGIN })
}

const http = createLuchRequest({
  baseURL: BASE_URL,
  timeout: REQUEST_TIMEOUT,
  header: {
    'Content-Type': 'application/json;charset=UTF-8',
  },
  paramsSerializer: serializeQueryParams,
  // 4xx/5xx 若仍返回 JSON 体，由拦截器统一解析 message
  validateStatus: (status: number) => status >= 200 && status < 600,
})

http.interceptors.request.use(
  async (config) => {
    if (config.data === null) {
      config.data = undefined
    }
    const customCfg = config as unknown as HttpRequestConfig
    if (customCfg._rawBody === undefined) {
      customCfg._rawBody = config.data
    } else {
      config.data = customCfg._rawBody
    }
    const token = getToken()
    const timestamp = getTimestamp()
    const nonce = generateNonce()

    // 竞态保护：受保护接口（含 /auth/info、/auth/logout）若会话签名密钥尚未初始化完成，主动等待其完毕。
    // 拿不到密钥时必须中止请求：继续发送会形成无签名请求，被网关判定 SIGN_FAIL 并累计风控分，
    // 批量并发（如系统配置页 12 个配置组）可瞬间顶满封禁阈值，误封正常用户。
    if (
      !customCfg.skipAuth &&
      !isAuthPublicUrl(config.url) &&
      !config.url?.includes('/auth/session-sign-init')
    ) {
      const currentSec = getSecurityConfig()
      if (!currentSec.sm3SignKey && !currentSec.sm4Key) {
        try {
          const initRes = (await requestSessionSignKey(http)) as unknown as {
            data?: SessionSignPayload
          } | null
          // 后端明确声明未启用签名/加密时（enabled=false）无需密钥，允许继续发送；
          // 声明已启用却未下发密钥，说明安全会话异常，必须中止
          const enabled = initRes?.data?.enabled === true
          const afterSec = getSecurityConfig()
          const signRequired =
            afterSec.sm3SignEnabled === true || afterSec.sm4EncryptEnabled === true
          if ((enabled || signRequired) && !afterSec.sm3SignKey && !afterSec.sm4Key) {
            clearSessionAndRedirectLogin()
            return Promise.reject(new LocalSecurityError('安全会话密钥不可用，请重新登录'))
          }
        } catch (err) {
          // 中止请求，绝不发出无签名请求；但仅在明确的未登录/鉴权失效时清理 Token 并跳转登录页，
          // 网络抖动或后端 5xx 时保留用户本地 Token，避免误踢下线。
          if (isSessionAuthFailureError(err)) {
            clearSessionAndRedirectLogin()
            return Promise.reject(new LocalSecurityError('安全会话已失效，请重新登录'))
          }
          return Promise.reject(new LocalSecurityError('网络连接异常或安全服务暂不可用，请稍后重试'))
        }
      }
    }

    config.header = {
      ...config.header,
      'X-Timestamp': timestamp,
      'X-Nonce': nonce,
      // 【安全加固 P0】携带会话 clientId，服务端据此从 Redis 查找临时签名密钥
      'X-Client-Id': getClientId(),
      // 声明为移动端：服务端据此在登录响应中返回 token。
      // Web 管理后台不声明该头，凭证只走 HttpOnly Cookie，不在响应体暴露。
      'X-Client-Platform': 'app',
    }

    if (token) {
      config.header.Authorization = token
    }

    // 以「手里是否已有密钥」为准，不要等 /auth/config 开关。
    // 生产环境整页刷新后，页面请求常早于 config 返回；若此时不签名，网关会 403，下拉刷新显示「加载失败」。
    const secConfig = getSecurityConfig()
    const isFormData = typeof FormData !== 'undefined' && config.data instanceof FormData

    // 模式 B：高危路径优先走 SM2 数字信封（哪怕请求体为空，也封装 '{}'，杜绝被后端空体信封强检拦截）。
    if (shouldUseEnvelope(config.url, config.method) && !isFormData) {
      const sealed = await trySealWithEnvelope(config, timestamp, nonce)
      if (sealed) {
        config.data = sealed.cipherBody
        config.header[ENVELOPE_HEADER] = sealed.envelopeHex
        config.header[KEY_VERSION_HEADER] = String(sealed.keyVersion)
        config.header['X-Encrypted-Payload'] = SM2_ENVELOPE_PROTOCOL
        config.header['X-Encrypted'] = '1'
        config.header['X-Accept-Encrypted'] = '1'
        ;(config as unknown as EnvelopeCarrier)._sm2Sealed = sealed
        applySignature(config, timestamp, nonce, secConfig)
        return config
      }
    }

    if (secConfig.sm4Key && !customCfg.skipEncrypt) {
      config.header['X-Accept-Encrypted'] = '1'
      if (config.data && !isFormData) {
        const plainStr = typeof config.data === 'string' ? config.data : JSON.stringify(config.data)
        config.data = encryptSm4(plainStr, secConfig.sm4Key)
        config.header['X-Encrypted'] = '1'
        config.header['X-Encrypted-Payload'] = 'SM4-GCM'
      }
    }

    applySignature(config, timestamp, nonce, secConfig)

    return config
  },
  (error) => Promise.reject(error),
)

// luch-request 响应拦截器返回 ApiResult 而非 HttpResponse
http.interceptors.response.use(
  ((response: HttpResponseLike) => {
    const secConfig = getSecurityConfig()
    // 仅信任后端明确声明的加密响应头，不再根据响应体形态猜测
    const payloadType = response?.header?.['x-encrypted-payload'] ?? response?.header?.['X-Encrypted-Payload']
    const isSm2EnvelopeResponse =
      typeof payloadType === 'string' && payloadType.toUpperCase() === SM2_ENVELOPE_PROTOCOL
    const isEncrypted = response?.header?.['x-encrypted'] === '1'
      || response?.header?.['X-Encrypted'] === '1'
      || (typeof payloadType === 'string' && payloadType.toUpperCase() === 'SM4-GCM')
      || isSm2EnvelopeResponse

    if (isEncrypted && typeof response.data === 'string') {
      // 模式 B：优先用本次请求的信封上下文解密响应
      const sealed = (response.config as unknown as HttpRequestConfig | undefined)?._sm2Sealed
      if (isSm2EnvelopeResponse && sealed) {
        try {
          const plainJson = decryptSealedResponse(sealed, response.data)
          try {
            response.data = JSON.parse(plainJson)
          } catch {
            response.data = plainJson
          }
        } catch (err) {
          console.error('响应数据 SM2-SM4-GCM 认证解密失败:', err)
          showToastOnce('响应数据认证解密失败')
          return Promise.reject(new Error('响应数据认证解密失败'))
        }
      } else {
        const { sm4Key } = secConfig
        if (!sm4Key) {
          showToastOnce('会话安全凭据缺失，请重新登录')
          return Promise.reject(new Error('响应数据解密失败：密钥未下发'))
        }
        let plainJson: string
        try {
          plainJson = decryptSm4(response.data, sm4Key)
        } catch (err) {
          console.error('响应数据国密 SM4-GCM 认证解密失败:', err)
          showToastOnce('响应数据认证解密失败')
          return Promise.reject(new Error('响应数据认证解密失败'))
        }
        try {
          response.data = JSON.parse(plainJson)
        } catch {
          response.data = plainJson
        }
      }
    }

    const rawBody = response.data
    const isJsonApiResult =
      rawBody !== null
      && typeof rawBody === 'object'
      && 'code' in (rawBody as Record<string, unknown>)

    if (!isJsonApiResult) {
      const httpStatus = response.statusCode
      const rawText = typeof rawBody === 'string' ? rawBody : ''
      if (httpStatus === 401) {
        const url = (response.config?.url || '') as string
        if (isAuthPublicUrl(url)) {
          showToastOnce('认证失败')
          return Promise.reject(new Error('未授权'))
        }
        showToastOnce('登录已过期')
        clearSessionAndRedirectLogin()
        return Promise.reject(new Error('登录已过期'))
      }
      if (httpStatus === 403 && rawText.includes('Invalid CORS request')) {
        const corsMsg = '跨域来源未授权，请检查服务端 CORS 允许来源配置'
        showGlobalErrorToast(corsMsg)
        const err = new Error(corsMsg)
        markErrorToastShown(err)
        return Promise.reject(err)
      }
      if (httpStatus !== undefined && httpStatus >= 400) {
        const statusMsg = extractApiErrorMessage({ code: 'ERR_BAD_STATUS', statusCode: httpStatus })
        showGlobalErrorToast(statusMsg)
        const err = new Error(statusMsg)
        markErrorToastShown(err)
        return Promise.reject(err)
      }
    }

    const res = rawBody as ApiResult
    const code = res?.code
    const message = res?.message || res?.msg

    if (isApiSuccessCode(code)) {
      return res
    }

    if (code === 401) {
      const url = (response.config?.url || '') as string
      if (isAuthPublicUrl(url)) {
        showToastOnce(message || '认证失败')
        return Promise.reject(new Error(message || '未授权'))
      }
      // 并发请求只提示一次，避免整屏都是“登录已过期”
      showToastOnce('登录已过期')
      clearSessionAndRedirectLogin()
      return Promise.reject(new Error(message || '未授权'))
    }

    if (code === 403) {
      const cfg = response.config as unknown as HttpRequestConfig | undefined
      // 风控滑块挑战：优先处理，避免被误报为普通「权限不足」
      if (hasRiskChallengeHeader(response?.header)) {
        return handleUniappRiskChallenge(cfg, message)
      }
      // SM2 公钥轮换或信封开关切换：先清缓存，首次自动重试，二次仍失败再提示用户
      if (hasSm2KeyExpiredHeader(response?.header)) {
        clearSm2PublicKeyCache()
        if (cfg && !cfg._isRetrySm2Key && !cfg.url?.includes('/auth/sm2-public-key')) {
          return retryUniappRequestWithFreshSm2Key(cfg)
        }
        const expiredMsg = message || '安全密钥已更新，请重试'
        showToastOnce(expiredMsg)
        return Promise.reject(new Error(expiredMsg))
      }
      if (
        cfg
        && isSignKeyExpiredMessage(message)
        && !cfg._isRetrySign
        && !cfg.url?.includes('/auth/session-sign-init')
      ) {
        return retryUniappRequestWithNewSignKey(cfg)
      }
      if (!cfg?.silent403) {
        showForbiddenOnce(message || '权限不足')
      }
      return Promise.reject(new Error('权限不足'))
    }

    if (code === 429) {
      showToastOnce(message || '操作过于频繁')
      return Promise.reject(new Error(message || '操作过于频繁'))
    }

    // 🔐 对会话签名初始化接口做静默过滤与登录态过期自愈：
    // 若客户端本地有 Token 却收到具备登录态要求或 401，说明服务端 Token 已失效，触发清理与重定向
    const reqUrl = (response.config?.url || '') as string
    if (reqUrl.includes('/auth/session-sign-init')) {
      if (getToken() && (message?.includes('具备登录态') || message?.includes('登录已过期') || code === 401)) {
        showToastOnce('登录已过期')
        clearSessionAndRedirectLogin()
      }
      return Promise.reject(
        Object.assign(new Error(message || '获取签名密钥失败'), { statusCode: code ?? response.statusCode }),
      )
    }

    const msg = message || '请求失败'
    showGlobalErrorToast(msg)
    const err = new Error(msg)
    markErrorToastShown(err)
    return Promise.reject(err)
  }) as unknown as Parameters<typeof http.interceptors.response.use>[0],
  ((rawError: unknown) => {
    const error = rawError as {
      data?: unknown
      statusCode?: number
      errMsg?: string
      header?: Record<string, string | number | boolean | null | undefined>
      config?: HttpRequestConfig
      code?: string
      raw?: { errMsg?: string; message?: string }
      response?: {
        data?: unknown
        statusCode?: number
        header?: Record<string, string | number | boolean | null | undefined>
      }
    }
    const secConfig = getSecurityConfig()
    // 请求拦截器抛出的本地安全错误没有 response，消息本身就是要展示给用户的原因，
    // 不能继续往下走兜底逻辑被覆写成「网络异常」。
    // 这里直接提示并打标记：高危信封接口有 19 个，其中一部分调用方没有写 catch，
    // 只靠页面 catch 会导致这些接口在公钥/加密失败时静默无提示；
    // 已打标记后，页面 catch 里的 toastLocalError / isErrorToastShown 都不会再弹第二次。
    if ((error as { isLocalSecurityError?: boolean }).isLocalSecurityError) {
      const localErr = error instanceof Error ? error : new Error('安全通道建立失败，请重试')
      showGlobalErrorToast(localErr.message || '安全通道建立失败，请重试')
      markErrorToastShown(localErr)
      return Promise.reject(localErr)
    }
    // 兼容 luch-request 4.x（响应信息位于 error.response 下）与旧版顶层结构
    const resp = error?.response ?? error
    const statusCode = resp?.statusCode ?? error?.statusCode
    const header = resp?.header ?? error?.header

    // 401 必须优先于解密处理：会话失效时响应通常仍带加密头，
    // 若先走解密分支，并发请求会同时弹“凭据缺失”，把页面刷满重复提示。
    const earlyUrl = error?.config?.url || ''
    if (statusCode === 401 && !isAuthPublicUrl(earlyUrl)) {
      showToastOnce('登录已过期')
      clearSessionAndRedirectLogin()
      const sessionErr = new Error('登录已过期')
      markErrorToastShown(sessionErr)
      return Promise.reject(sessionErr)
    }

    // 仅信任后端明确声明的加密响应头，解密失败必须显式报错（Fail-Closed）
    const payloadType = header?.['x-encrypted-payload'] ?? header?.['X-Encrypted-Payload']
    const isSm2EnvelopeErr =
      typeof payloadType === 'string' && payloadType.toUpperCase() === SM2_ENVELOPE_PROTOCOL
    const isEncrypted = Boolean(
      header?.['x-encrypted'] === '1'
      || header?.['X-Encrypted'] === '1'
      || (typeof payloadType === 'string' && payloadType.toUpperCase() === 'SM4-GCM')
      || isSm2EnvelopeErr,
    )
    const encryptedData = resp?.data ?? error?.data
    if (isEncrypted && typeof encryptedData === 'string') {
      // 模式 B：用本次请求的信封上下文解密错误响应
      const sealedErr = (error?.config as unknown as EnvelopeCarrier)?._sm2Sealed
      if (isSm2EnvelopeErr && sealedErr) {
        try {
          const plainJson = decryptSealedResponse(sealedErr, encryptedData)
          let parsedData: unknown
          try {
            parsedData = JSON.parse(plainJson)
          } catch {
            parsedData = plainJson
          }
          if (parsedData && typeof parsedData === 'object') {
            // 与模式 A 分支保持一致：两个位置都写，
            // 后续取错误消息的代码可能读 error.data，也可能读 error.response.data。
            error.data = parsedData
            if (error?.response) {
              error.response.data = parsedData
            }
          }
        } catch (err) {
          console.error('错误响应 SM2-SM4-GCM 认证解密失败:', err)
          showToastOnce('响应数据认证解密失败')
          return Promise.reject(new Error('响应数据认证解密失败'))
        }
      } else {
        const { sm4Key } = secConfig
        if (!sm4Key) {
          showToastOnce('会话安全凭据缺失，请重新登录')
          return Promise.reject(new Error('响应数据解密失败：密钥未下发'))
        }
        let plainJson: string
        try {
          plainJson = decryptSm4(encryptedData, sm4Key)
        } catch (err) {
          console.error('错误响应国密 SM4-GCM 认证解密失败:', err)
          showToastOnce('响应数据认证解密失败')
          return Promise.reject(new Error('响应数据认证解密失败'))
        }
        let parsedData: unknown
        try {
          parsedData = JSON.parse(plainJson)
        } catch {
          parsedData = plainJson
        }
        if (error?.response) {
          error.response.data = parsedData
        }
        error.data = parsedData
      }
    }

    const url = error?.config?.url || ''
    if (url.includes('/auth/session-sign-init')) {
      if (statusCode === 401 && getToken()) {
        emitHttpToast('登录已过期', 'warning')
        clearSessionAndRedirectLogin()
      }
      return Promise.reject(error)
    }

    // H5 下拉刷新/切后台会 abort 进行中的请求，不能当失败处理，更不能触发清密钥重试
    if (isBenignRequestError(error)) {
      return Promise.reject(error)
    }

    const msg = extractApiErrorMessage(error, '网络异常')
    const cfg = error?.config

    // 风控滑块挑战：优先拦截，支持宿主注入滑块弹窗获取票据后重放
    if (statusCode === 403 && hasRiskChallengeHeader(header)) {
      return handleUniappRiskChallenge(cfg, msg)
    }

    // SM2 公钥轮换或信封开关切换：清理缓存并自动重试一次
    if (statusCode === 403 && hasSm2KeyExpiredHeader(header)) {
      clearSm2PublicKeyCache()
      if (cfg && !cfg._isRetrySm2Key && !url.includes('/auth/sm2-public-key')) {
        return retryUniappRequestWithFreshSm2Key(cfg)
      }
      const expiredMsg = msg || '安全密钥已更新，请重试'
      showGlobalErrorToast(expiredMsg)
      const expiredErr = new Error(expiredMsg)
      markErrorToastShown(expiredErr)
      return Promise.reject(expiredErr)
    }

    // 只有签名密钥失效才重新协商；普通权限不足(403)不能重置会话密钥
    if (
      cfg
      && isSignKeyExpiredMessage(msg)
      && !cfg._isRetrySign
      && !url.includes('/auth/session-sign-init')
    ) {
      return retryUniappRequestWithNewSignKey(cfg)
    }
    showGlobalErrorToast(msg)
    const err = new Error(msg)
    markErrorToastShown(err)
    return Promise.reject(err)
  }) as unknown as Parameters<typeof http.interceptors.response.use>[1],
)

export default http

export const get = <T = unknown>(
  url: string,
  params?: object,
  config?: { silent403?: boolean },
) =>
  http.get(url, { params, ...config } as unknown as RequestMethodConfigArg) as unknown as Promise<ApiResult<T>>

export const post = <T = unknown>(
  url: string,
  data?: unknown,
  config?: { params?: Record<string, unknown>; skipEncrypt?: boolean },
) =>
  http.post(url, (data === null ? undefined : data) as Record<string, unknown> | undefined, {
    params: config?.params,
    skipEncrypt: config?.skipEncrypt,
  } as unknown as RequestMethodConfigArg) as unknown as Promise<ApiResult<T>>

export const put = <T = unknown>(
  url: string,
  data?: unknown,
  config?: { params?: Record<string, unknown> },
) =>
  http.put(url, (data === null ? undefined : data) as Record<string, unknown> | undefined, {
    params: config?.params,
  }) as unknown as Promise<ApiResult<T>>

// luch-request 4.x 的 delete 快捷方法不再接受请求体，统一走 request 以保留 data 能力
export const del = <T = unknown>(
  url: string,
  config?: { params?: Record<string, unknown>; data?: unknown },
) =>
  http.request({
    url,
    method: 'DELETE',
    params: config?.params,
    data: config?.data,
  }) as unknown as Promise<ApiResult<T>>

