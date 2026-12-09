import axios, { AxiosInstance, AxiosResponse, InternalAxiosRequestConfig, AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'
import type { ApiResult } from '@/shared/http/types'
import { isApiSuccessCode } from './api-response'
import { getErrorMessage, markErrorToastShown, isErrorToastShown } from './axiosError'
import { generateNonce, getTimestamp, encryptSm4, decryptSm4, signHmacSm3 } from '@/shared/security/crypto'
import {
  ENVELOPE_HEADER,
  KEY_VERSION_HEADER,
  SM2_ENVELOPE_PROTOCOL,
  createSealedRequest,
  decryptSealedResponse,
  type SealedRequest,
  type Sm2PublicKeyInfo,
} from '@/shared/security/sm2-envelope'
import {
  getSecurityConfig,
  getClientId,
  requestSessionSignKey,
  clearSignKeys,
  isSessionAuthFailureError,
} from '@/shared/security/security-config'

export type { ApiResult } from '@/shared/http/types'
export { getErrorMessage, isErrorToastShown }

/**
 * HTTP 运行时回调。
 *
 * <p>HTTP 层不再直接依赖 router 与 Pinia store，改由组合根（app/bootstrap）通过
 * {@link configureHttp} 注入。这样 shared/http 可保持零向上依赖，彻底斩断
 * http ↔ router ↔ userStore 的级联循环。</p>
 */
export interface HttpRuntimeCallbacks {
  /** 是否已登录（用于避免未登录时反复请求会话密钥） */
  isLoggedIn?: () => boolean
  /** 会话失效（401）时的统一处理：清理会话并跳转登录页 */
  onUnauthorized?: () => void
  /** 风控人机挑战（403 + X-Risk-Challenge: slide）回调：弹出滑块验证并返回一次性 ticket */
  onRiskChallenge?: () => Promise<string | null>
}

let httpCallbacks: HttpRuntimeCallbacks = {}

/** 装配 HTTP 运行时回调（由组合根调用，可重复覆盖） */
export function configureHttp(callbacks: HttpRuntimeCallbacks): void {
  httpCallbacks = { ...httpCallbacks, ...callbacks }
}

let lastForbiddenToastAt = 0
function showForbiddenOnce(message: string) {
  const now = Date.now()
  if (now - lastForbiddenToastAt < 2000) return
  lastForbiddenToastAt = now
  ElMessage.error(message)
}

/** 同一类提示在短时间窗口内只展示一次，避免并发请求把页面刷出多条重复 Toast */
const TOAST_DEDUPE_WINDOW_MS = 3000
const recentToastAt = new Map<string, number>()

function showMessageOnce(message: string, type: 'error' | 'warning' = 'error') {
  const key = `${type}:${message}`
  const now = Date.now()
  const last = recentToastAt.get(key)
  if (last != null && now - last < TOAST_DEDUPE_WINDOW_MS) return
  if (recentToastAt.size > 50) {
    for (const [item, at] of recentToastAt) {
      if (now - at >= TOAST_DEDUPE_WINDOW_MS) recentToastAt.delete(item)
    }
  }
  recentToastAt.set(key, now)
  if (type === 'warning') {
    ElMessage.warning(message)
  } else {
    ElMessage.error(message)
  }
}

function rejectWithToast(message: string, source?: unknown): Promise<never> {
  const err = source instanceof Error ? source : new Error(message)
  if (!err.message) {
    err.message = message
  }
  markErrorToastShown(err)
  return Promise.reject(err)
}

function resolveBodyMessage(message?: string, fallback = '请求失败') {
  return message || fallback
}

/** 并发请求同时收到 401 时，只清理一次会话、只跳转一次登录页 */
let lastSessionClearAt = 0
function clearSessionAndRedirectLogin() {
  const now = Date.now()
  if (now - lastSessionClearAt < 2000) return
  lastSessionClearAt = now
  try {
    httpCallbacks.onUnauthorized?.()
  } catch {
    /* 回调尚未装配时忽略 */
  }
}

/** 公开认证接口（登录前尚未持有会话，不主动触发需要登录态的密钥补签） */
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

/** 用于冷启动探测当前是否已登录的接口 */
function isSessionProbeUrl(url?: string): boolean {
  if (!url) return false
  const path = url.split('?')[0]
  return path === '/auth/info' || path.endsWith('/auth/info')
}

function isFrontendLoggedIn(): boolean {
  if (!httpCallbacks.isLoggedIn) return true
  try {
    return httpCallbacks.isLoggedIn()
  } catch {
    return false
  }
}

/**
 * 未登录冷启动探测 /auth/info 时的 401 或会话密钥不可用属于正常“当前未登录”，
 * 由路由守卫静默跳转登录页，不弹“安全会话已失效/登录已过期”错误提示；
 * 若前端已处于登录态（isLoggedIn === true），会话中途失效仍必须显式提示。
 */
function shouldSuppressUnauthedProbeToast(url?: string): boolean {
  return isSessionProbeUrl(url) && !isFrontendLoggedIn()
}

/**
 * 按 RFC 3986 编码查询参数（空格编码为 %20 而非 +），保证实际发包 URL 与签名口径逐字节一致。
 */
export function serializeQueryParams(params?: unknown): string {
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

const service: AxiosInstance = axios.create({
  baseURL: '/api',
  timeout: 15000,
  withCredentials: true,
  headers: {
    'Content-Type': 'application/json;charset=UTF-8',
  },
  paramsSerializer: serializeQueryParams,
})

function isSignKeyExpiredMessage(text?: string): boolean {
  if (!text) return false
  return (
    text.includes('签名密钥') ||
    text.includes('加密会话密钥') ||
    text.includes('签名验证失败') ||
    text.includes('X-Signature')
  )
}

type CustomAxiosRequestConfig = InternalAxiosRequestConfig & {
  silent403?: boolean
  _rawBody?: unknown
  _isRetrySign?: boolean
  _isRetrySm2Key?: boolean
  _isRetryChallenge?: boolean
  /** 跳过请求/响应加密：仅用于登出这类「服务端会在处理期间删除密钥」的接口 */
  skipEncrypt?: boolean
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

/** 重试前清理上一轮附加的安全/加密/信封请求头与信封上下文，防止服务端开关变化后旧头残留 */
function stripSecurityHeaders(cfg: CustomAxiosRequestConfig): void {
  const headers = cfg.headers as
    | (Record<string, unknown> & { delete?: (name: string) => void })
    | undefined
  if (headers) {
    for (const name of SECURITY_HEADER_NAMES) {
      if (typeof headers.delete === 'function') {
        headers.delete(name)
      } else {
        delete headers[name]
        delete headers[name.toLowerCase()]
      }
    }
  }
  delete (cfg as EnvelopeCarrier)._sm2Sealed
}

/** 大小写不敏感读取指定响应头字符串 */
function getResponseHeader(headers: unknown, targetName: string): string {
  if (!headers || typeof headers !== 'object') return ''
  const lowerTarget = targetName.toLowerCase()
  const record = headers as Record<string, unknown> & { get?: (name: string) => unknown }
  if (typeof record.get === 'function') {
    const val = record.get(lowerTarget) ?? record.get(targetName)
    return String(val ?? '').trim()
  }
  for (const [k, v] of Object.entries(record)) {
    if (k.toLowerCase() === lowerTarget) {
      return String(v ?? '').trim()
    }
  }
  return ''
}

/** 大小写不敏感判断响应头是否包含 X-Sm2-Key-Expired: 1 */
function hasSm2KeyExpiredHeader(headers: unknown): boolean {
  return getResponseHeader(headers, 'X-Sm2-Key-Expired') === '1'
}

/** 大小写不敏感判断响应头是否要求滑块风控挑战（X-Risk-Challenge: slide） */
function hasRiskChallengeHeader(headers: unknown): boolean {
  return getResponseHeader(headers, 'X-Risk-Challenge').toLowerCase() === 'slide'
}

/** 携带模式 B 信封上下文的请求配置，供响应拦截器取响应子密钥解密 */
type EnvelopeCarrier = CustomAxiosRequestConfig & {
  _sm2Sealed?: SealedRequest
}

/**
 * 需要走 SM2 数字信封（模式 B）的高危路径。
 *
 * <p>这些接口要么在登录前调用（无会话密钥可用），要么涉及口令/手机号/邮箱等
 * 敏感凭据传输。模式 B 不依赖任何服务端存储的密钥，因此即使 Redis 被清空也能正常工作。</p>
 *
 * <p><b>路径必须与后端 Controller 的真实映射逐一对应</b>，否则该接口会静默退回模式 A，
 * 失去「每请求一次性密钥」的保护。当前清单依据：
 * <ul>
 *   <li>{@code AuthController}（{@code @RequestMapping("/auth")}）</li>
 *   <li>{@code ProfileController}（{@code @RequestMapping("/auth/profile")}）</li>
 * </ul></p>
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
  // 以下四个是「绑定/改密前先发验证码」的接口，请求体同样携带手机号或邮箱。
  // 不纳入信封会让这些请求退回会话密钥模式，失去每请求一次性密钥的保护，
  // 与「含手机号/邮箱需防枚举」的设计意图不一致。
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

/** 动态路径的高危资金操作接口（如退款、退款重试），同样强制走 SM2 数字信封 */
const ENVELOPE_PATTERNS = [
  /^\/pay\/order\/[^/]+\/refund$/,
  /^\/pay\/refund\/[^/]+\/retry$/,
]

/**
 * 判断当前请求是否应使用模式 B 信封。
 *
 * <p>只有服务端下发了公钥、请求是写方法、且路径命中高危清单时才启用。
 * 其余请求继续走模式 A 会话密钥，避免无谓的 SM2 开销。</p>
 */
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

/**
 * 构建参与签名与信封 AAD 的完整路径（去 /api 前缀 + 拼接 query + 解码）。
 */
function buildSignedPath(config: CustomAxiosRequestConfig): string {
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

/**
 * 请求拦截器阶段抛出的本地安全错误。
 *
 * <p>这类错误没有 {@code response}，message 本身就是给用户看的提示。
 * 响应错误拦截器必须原样透传，否则会被兜底逻辑覆写成「网络异常」，
 * 用户就看不到「安全公钥获取失败」这类真正的原因。</p>
 */
class LocalSecurityError extends Error {
  readonly isLocalSecurityError = true
  readonly silent: boolean

  constructor(message: string, options?: { cause?: unknown; silent?: boolean }) {
    super(message, options?.cause !== undefined ? { cause: options.cause } : undefined)
    this.silent = options?.silent ?? false
  }
}

/**
 * 尝试用模式 B 信封加密请求体。
 *
 * <p><b>降级边界：</b>只有「服务端明确返回未启用模式 B」才返回 null 交给调用方降级；
 * 拿不到公钥（网络故障或被中间人阻断）与加密失败都会抛错中止请求。
 * 此前这两种情况都会静默退回会话密钥模式，而会话密钥由服务端明文下发，
 * 攻击者只要阻断公钥接口，就能把登录等请求逼进他可以解密的通道。</p>
 *
 * @throws LocalSecurityError 公钥不可获取或信封加密失败
 */
async function trySealWithEnvelope(
  config: CustomAxiosRequestConfig,
  timestamp: string,
  nonce: string,
): Promise<SealedRequest | null> {
  let keyInfo: Sm2PublicKeyInfo | null
  try {
    keyInfo = await ensureSm2PublicKey()
  } catch (err) {
    console.error('[SM2 信封] 获取公钥失败，已中止高危请求:', err)
    throw new LocalSecurityError('无法获取安全公钥，已中止本次请求。请检查网络后刷新页面重试', { cause: err })
  }
  if (!keyInfo) {
    // 服务端明确未启用模式 B（例如未配置 SM2 私钥的环境）：属于合法配置状态，允许退回会话密钥模式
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
    console.error('[SM2 信封] 加密失败，已中止高危请求:', err)
    throw new LocalSecurityError('请求加密失败，已中止本次提交。请刷新页面后重试', { cause: err })
  }
}

/**
 * 完成请求签名并返回配置。
 *
 * <p>签名串为 {@code 方法\n路径\n时间戳\nNonce\n请求体}。
 * 注意请求体此时可能已被加密（模式 A/B），签名对象是「实际发出的密文体」，
 * 与后端验签口径一致。</p>
 *
 * @param skipBodySign 保留参数，当前签名始终基于最终 body
 */
function signAndReturn(
  config: CustomAxiosRequestConfig,
  timestamp: string,
  nonce: string,
  secConfig: ReturnType<typeof getSecurityConfig>,
  _skipBodySign: boolean,
): CustomAxiosRequestConfig {
  const isSignEnabled =
    Boolean(secConfig.sm3SignKey) &&
    (secConfig.sm3SignEnabled !== false || secConfig.sm2SignEnabled !== false)
  if (!isSignEnabled) {
    return config
  }
  let bodyStr = ''
  if (config.data && !(config.data instanceof FormData)) {
    bodyStr = typeof config.data === 'string' ? config.data : JSON.stringify(config.data)
    bodyStr = bodyStr.trim()
    if (bodyStr.startsWith('"') && bodyStr.endsWith('"') && bodyStr.length > 2) {
      bodyStr = bodyStr.substring(1, bodyStr.length - 1)
    }
  }
  const fullPath = buildSignedPath(config)
  const signContent = `${config.method?.toUpperCase()}\n${fullPath}\n${timestamp}\n${nonce}\n${bodyStr}`
  const signature = signHmacSm3(signContent, secConfig.sm3SignKey || '')
  if (signature) {
    config.headers['X-Signature'] = signature
  }
  return config
}

/** 并发 403 签名密钥过期时复用同一次重协商，防止互相 clearSignKeys 冲掉 Redis 新密钥 */
let signKeyRetryLock: Promise<unknown> | null = null

async function retryRequestWithNewSignKey(cfg: CustomAxiosRequestConfig): Promise<AxiosResponse> {
  cfg._isRetrySign = true
  if (!signKeyRetryLock) {
    signKeyRetryLock = (async () => {
      clearSignKeys()
      await requestSessionSignKey(service)
    })().finally(() => {
      signKeyRetryLock = null
    })
  }
  try {
    await signKeyRetryLock
    stripSecurityHeaders(cfg)
    if (cfg._rawBody !== undefined) {
      cfg.data = cfg._rawBody
    }
    return service(cfg)
  } catch (err) {
    return Promise.reject(err)
  }
}

/**
 * SM2 公钥版本失效或开关切换时，清空公钥缓存并自动重发一次原请求（403 由网关拦截，无业务副作用）。
 */
function retryRequestWithFreshSm2Key(cfg: CustomAxiosRequestConfig): Promise<AxiosResponse> {
  cfg._isRetrySm2Key = true
  clearSm2PublicKeyCache()
  stripSecurityHeaders(cfg)
  if (cfg._rawBody !== undefined) {
    cfg.data = cfg._rawBody
  }
  return service(cfg)
}

/**
 * 命中风控人机挑战（403 + X-Risk-Challenge: slide）时，弹出滑块验证，
 * 验证通过后携带一次性 X-Slider-Ticket 自动重放原请求。
 */
async function handleRiskChallengeAndRetry(
  cfg: CustomAxiosRequestConfig,
  fallbackMessage: string,
): Promise<AxiosResponse> {
  if (!httpCallbacks.onRiskChallenge) {
    showForbiddenOnce(fallbackMessage)
    return rejectWithToast(fallbackMessage)
  }
  const ticket = await httpCallbacks.onRiskChallenge()
  if (!ticket) {
    const cancelMsg = '已取消安全验证，请重试'
    showMessageOnce(cancelMsg, 'warning')
    return rejectWithToast(cancelMsg)
  }
  cfg._isRetryChallenge = true
  stripSecurityHeaders(cfg)
  if (cfg._rawBody !== undefined) {
    cfg.data = cfg._rawBody
  }
  cfg.headers = cfg.headers || ({} as CustomAxiosRequestConfig['headers'])
  cfg.headers['X-Slider-Ticket'] = ticket
  return service(cfg)
}

/**
 * 缓存 SM2 公钥，避免每个高危请求都先拉一次公钥。
 * 后端轮换密钥时返回 403 + X-Sm2-Key-Expired，届时清空缓存重新拉取。
 */
let sm2KeyCache: Sm2PublicKeyInfo | null = null
let sm2KeyPromise: Promise<Sm2PublicKeyInfo | null> | null = null

/**
 * 获取并缓存 SM2 公钥。
 *
 * <p>公钥本身不敏感，可安全公开；这里用单例 Promise 防止并发重复请求。</p>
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
      // 注意：响应拦截器已把 ApiResult 解包返回，因此这里的 res 就是 { code, message, data }，
      // 公钥对象位于 res.data。此前的 res.data?.data 会取到 undefined，
      // 导致每次判定都拿不到公钥、静默降级为会话密钥模式（模式 A），
      // 表现为「信封代码写了但线上从未生效」。
      const res = await service.get('/auth/sm2-public-key')
      const payload = res?.data
      if (payload && payload.enabled && payload.publicKey) {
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

service.interceptors.request.use(
  async (config) => {
    // Axios 会把 null body 序列化为字面量字符串 "null"（typeof null === 'object'），
    // 而前端签名逻辑对 null 判定为空串 "" -> 导致网关验签失败 403。
    if (config.data === null) {
      config.data = undefined
    }
    const customCfg = config as CustomAxiosRequestConfig
    if (customCfg._rawBody === undefined) {
      customCfg._rawBody = config.data
    } else {
      config.data = customCfg._rawBody
    }

    // 自动植入时间戳、Nonce、ClientId 防重放 Request Headers
    const timestamp = getTimestamp()
    const nonce = generateNonce()

    // 竞态保护：针对需要会话密钥的请求（含 /auth/info、/auth/logout），若密钥还未获取，主动等待单例密钥获取。
    // 拿不到密钥时必须中止请求：继续发送会形成无签名请求，被网关判定 SIGN_FAIL 并累计风控分，
    // 批量并发（如系统配置页 12 个配置组）可瞬间顶满封禁阈值，误封正常用户。
    if (
      !isAuthPublicUrl(config.url) &&
      !config.url?.includes('/auth/session-sign-init')
    ) {
      const currentSec = getSecurityConfig()
      if (!currentSec.sm3SignKey && !currentSec.sm4Key) {
        try {
          const initRes = await requestSessionSignKey(service)
          // 后端明确声明未启用签名/加密时（enabled=false）无需密钥，允许继续发送；
          // 声明已启用却未下发密钥，说明安全会话异常，必须中止
          const enabled = initRes?.data?.enabled === true
          const afterSec = getSecurityConfig()
          const signRequired =
            afterSec.sm3SignEnabled === true || afterSec.sm4EncryptEnabled === true
          if ((enabled || signRequired) && !afterSec.sm3SignKey && !afterSec.sm4Key) {
            const silent = shouldSuppressUnauthedProbeToast(config.url)
            clearSessionAndRedirectLogin()
            return Promise.reject(new LocalSecurityError('安全会话密钥不可用，请重新登录', { silent }))
          }
        } catch (err) {
          // 中止请求，绝不发出无签名请求；但仅在明确的未登录/鉴权失效时清理会话并跳登录页，
          // 网络抖动或后端 5xx 时保留用户已登录态，避免误踢下线。
          const silent = shouldSuppressUnauthedProbeToast(config.url)
          if (isSessionAuthFailureError(err)) {
            clearSessionAndRedirectLogin()
            return Promise.reject(new LocalSecurityError('安全会话已失效，请重新登录', { silent, cause: err }))
          }
          return Promise.reject(
            new LocalSecurityError('网络连接异常或安全服务暂不可用，请稍后重试', { silent, cause: err }),
          )
        }
      }
    }

    config.headers['X-Timestamp'] = timestamp
    config.headers['X-Nonce'] = nonce
    // 【安全加固 P0】携带会话 clientId，服务端据此从 Redis 查找临时签名密钥
    config.headers['X-Client-Id'] = getClientId()

    // 读取运行时下发的安全策略（闭包保存，不挂 window，密钥未下发时不启用加密/签名）
    const secConfig = getSecurityConfig()
    const isFormData = config.data instanceof FormData

    // 模式 B：高危路径优先走 SM2 数字信封（每请求一次性密钥，不依赖本地残留密钥）。
    // 即使请求体为空（如退款重试/全额退款），也封装空 JSON 信封体，防止与服务端防空体降级策略冲突。
    if (shouldUseEnvelope(config.url, config.method) && !isFormData) {
      const sealed = await trySealWithEnvelope(config, timestamp, nonce)
      if (sealed) {
        config.data = sealed.cipherBody
        config.headers[ENVELOPE_HEADER] = sealed.envelopeHex
        config.headers[KEY_VERSION_HEADER] = String(sealed.keyVersion)
        config.headers['X-Encrypted-Payload'] = SM2_ENVELOPE_PROTOCOL
        config.headers['X-Encrypted'] = '1'
        config.headers['X-Accept-Encrypted'] = '1'
        // 缓存到 config 上，响应拦截器据此取响应子密钥解密
        ;(config as EnvelopeCarrier)._sm2Sealed = sealed
        // 信封已加密，跳过模式 A 的 SM4 分支
        return signAndReturn(config, timestamp, nonce, secConfig, true)
      }
    }

    if (secConfig.sm4Key && secConfig.sm4EncryptEnabled !== false && !customCfg.skipEncrypt) {
      config.headers['X-Accept-Encrypted'] = '1'
      config.headers['X-Encrypted-Payload'] = 'SM4-GCM'
      if (config.data && !isFormData) {
        const plainStr = typeof config.data === 'string' ? config.data : JSON.stringify(config.data)
        config.data = encryptSm4(plainStr, secConfig.sm4Key)
        config.headers['X-Encrypted'] = '1'
      }
    }

    return signAndReturn(config, timestamp, nonce, secConfig, false)
  },
  async (error) => {
    console.error('请求错误:', error)
    return Promise.reject(error)
  },
)

service.interceptors.response.use(
  async (response: AxiosResponse) => {
    const secConfig = getSecurityConfig()
    // 仅信任后端明确声明的加密响应头，不再根据响应体形态猜测，避免把明文误判为密文
    const payloadType = response?.headers?.['x-encrypted-payload']
    const isSm2EnvelopeResponse =
      typeof payloadType === 'string' && payloadType.toUpperCase() === SM2_ENVELOPE_PROTOCOL
    const isEncrypted = response?.headers?.['x-encrypted'] === '1'
      || (typeof payloadType === 'string' && payloadType.toUpperCase() === 'SM4-GCM')
      || isSm2EnvelopeResponse

    // 二进制流下载场景（responseType='blob'）：仅当响应为加密串或 JSON 提示体时才转文本解包，真实文件流原样放行
    if (
      (response.config.responseType === 'blob' || response.config.responseType === 'arraybuffer')
      && typeof Blob !== 'undefined'
      && response.data instanceof Blob
    ) {
      const contentType = String(response.headers?.['content-type'] || response.data.type || '').toLowerCase()
      if (!isEncrypted && !contentType.includes('application/json')) {
        return response
      }
      const blobText = await response.data.text()
      if (isEncrypted) {
        response.data = blobText
      } else {
        try {
          response.data = JSON.parse(blobText)
        } catch {
          response.data = blobText
        }
      }
    }

    if (isEncrypted && typeof response.data === 'string') {
      // 模式 B：优先用本次请求的信封上下文解密响应
      const sealed = (response.config as EnvelopeCarrier)?._sm2Sealed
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
          showMessageOnce('响应数据认证解密失败，请刷新页面后重试')
          return rejectWithToast('响应数据认证解密失败')
        }
      } else {
        const { sm4Key } = secConfig
        if (!sm4Key) {
          // 不在这里逐条弹窗：并发请求会同时命中该分支，统一去重并只处理一次会话
          showMessageOnce('会话安全凭据缺失，无法解密响应数据，请重新登录')
          clearSessionAndRedirectLogin()
          return rejectWithToast('响应数据解密失败：密钥未下发')
        }
        let plainJson: string
        try {
          plainJson = decryptSm4(response.data, sm4Key)
        } catch (err) {
          console.error('响应数据国密 SM4-GCM 认证解密失败:', err)
          showMessageOnce('响应数据认证解密失败，请刷新页面后重试')
          return rejectWithToast('响应数据认证解密失败')
        }
        try {
          response.data = JSON.parse(plainJson)
        } catch {
          response.data = plainJson
        }
      }
    }

    const res = response.data
    const { code, message } = res

    if (isApiSuccessCode(code)) {
      return res
    }

    const cfg = response.config as CustomAxiosRequestConfig
    const text = resolveBodyMessage(message)

    if (code === 401) {
      if (isAuthPublicUrl(cfg.url)) {
        showMessageOnce(text || '认证失败')
        return rejectWithToast(text || '认证失败')
      }
      // 并发请求只提示一次，避免整屏都是“登录已过期”；未登录冷启动探测时静默跳转
      if (!shouldSuppressUnauthedProbeToast(cfg?.url)) {
        showMessageOnce('登录已过期，请重新登录')
      }
      clearSessionAndRedirectLogin()
      return rejectWithToast(text || '未授权')
    }

    if (code === 403) {
      // 风控滑块挑战：弹出滑块验证并在通过后自动携带 X-Slider-Ticket 重放原请求
      if (
        hasRiskChallengeHeader(response?.headers) &&
        cfg &&
        !cfg._isRetryChallenge &&
        !cfg.url?.includes('/auth/slider-verify')
      ) {
        return handleRiskChallengeAndRetry(cfg, text || '当前操作触发风控校验，请完成安全验证后重试')
      }
      // SM2 密钥版本失效或信封开关切换：先清公钥缓存，首次自动重试，二次仍失败再提示用户
      if (hasSm2KeyExpiredHeader(response?.headers)) {
        clearSm2PublicKeyCache()
        if (cfg && !cfg._isRetrySm2Key && !cfg.url?.includes('/auth/sm2-public-key')) {
          return retryRequestWithFreshSm2Key(cfg)
        }
        showMessageOnce(text || '安全密钥已更新，请刷新页面后重试')
        return rejectWithToast(text || '安全密钥已更新，请刷新页面后重试')
      }
      // 🔐 自动静默恢复：签名密钥过期时自动重新协商并发起一次重试
      if (isSignKeyExpiredMessage(text) && !cfg._isRetrySign && !cfg.url?.includes('/auth/session-sign-init')) {
        return retryRequestWithNewSignKey(cfg)
      }
      if (!cfg?.silent403) {
        showForbiddenOnce(text || '权限不足，无法操作')
      }
      return rejectWithToast('权限不足')
    }

    if (code === 429) {
      showMessageOnce(text || '操作过于频繁，请稍后再试', 'warning')
      return rejectWithToast(text || '操作过于频繁，请稍后再试')
    }

    if (cfg?.url?.includes('/auth/session-sign-init')) {
      return Promise.reject(Object.assign(new Error(text || '获取签名密钥失败'), { statusCode: code }))
    }

    showMessageOnce(text)
    return rejectWithToast(text)
  },
  async (error) => {
    console.error('响应错误:', error)

    // 请求拦截器抛出的本地安全错误没有 response，消息本身就是要展示给用户的原因，
    // 不能继续往下走兜底逻辑被覆写成「网络异常」。
    // 这里直接提示并打标记：高危信封接口有 19 个，其中一部分调用方没有写 catch，
    // 只靠页面 catch 会导致这些接口在公钥/加密失败时静默无提示；
    // 已打标记后，页面 catch 里的 toastLocalError / isErrorToastShown 都不会再弹第二次。
    if ((error as { isLocalSecurityError?: boolean })?.isLocalSecurityError) {
      if (!(error as { silent?: boolean }).silent) {
        const message = getErrorMessage(error) || '安全通道建立失败，请刷新页面后重试'
        showMessageOnce(message)
      }
      markErrorToastShown(error)
      return Promise.reject(error)
    }

    const cfg = error.config as CustomAxiosRequestConfig | undefined

    // 401 必须优先于解密处理：会话失效时响应通常仍带加密头，
    // 若先走解密分支，并发请求会同时弹“凭据缺失”，把页面刷满重复提示。
    if (error.response?.status === 401 && !isAuthPublicUrl(cfg?.url)) {
      if (!shouldSuppressUnauthedProbeToast(cfg?.url)) {
        showMessageOnce('登录已过期，请重新登录')
      }
      clearSessionAndRedirectLogin()
      markErrorToastShown(error)
      return Promise.reject(error)
    }

    if (error.response) {
      if (typeof Blob !== 'undefined' && error.response.data instanceof Blob) {
        const rawErrText = await error.response.data.text()
        const payloadTypeErr = error.response.headers?.['x-encrypted-payload']
        const isEncErr = error.response.headers?.['x-encrypted'] === '1'
          || (typeof payloadTypeErr === 'string'
            && (payloadTypeErr.toUpperCase() === 'SM4-GCM' || payloadTypeErr.toUpperCase() === SM2_ENVELOPE_PROTOCOL))
        if (isEncErr) {
          error.response.data = rawErrText
        } else {
          try {
            error.response.data = JSON.parse(rawErrText)
          } catch {
            error.response.data = rawErrText
          }
        }
      }
      const secConfig = getSecurityConfig()
      // 仅信任后端明确声明的加密响应头，解密失败必须显式报错（Fail-Closed）
      const payloadType = error.response.headers?.['x-encrypted-payload']
      const isSm2EnvelopeErr =
        typeof payloadType === 'string' && payloadType.toUpperCase() === SM2_ENVELOPE_PROTOCOL
      const isEncrypted = error.response.headers?.['x-encrypted'] === '1'
        || (typeof payloadType === 'string' && payloadType.toUpperCase() === 'SM4-GCM')
        || isSm2EnvelopeErr
      if (isEncrypted && typeof error.response.data === 'string') {
        // 模式 B：错误响应同样要用本次请求的信封上下文（响应子密钥 + 响应 AAD）解密。
        // 之前这里只处理 SM4-GCM，导致未登录时调用 /auth/sms-code 等信封接口返回
        // 业务错误（如 400）时，会误走模式 A 分支并报「会话安全凭据缺失」，
        // 用户看到的是「密钥未下发」这种与真实原因无关的提示。
        const sealedErr = (error.config as EnvelopeCarrier)?._sm2Sealed
        if (isSm2EnvelopeErr && sealedErr) {
          try {
            const plainJson = decryptSealedResponse(sealedErr, error.response.data)
            try {
              error.response.data = JSON.parse(plainJson)
            } catch {
              error.response.data = plainJson
            }
          } catch (err) {
            console.error('错误响应 SM2-SM4-GCM 认证解密失败:', err)
            showMessageOnce('响应数据认证解密失败，请刷新页面后重试')
            return rejectWithToast('响应数据认证解密失败')
          }
        } else {
          const { sm4Key } = secConfig
          if (!sm4Key) {
            showMessageOnce('会话安全凭据缺失，无法解密响应数据，请重新登录')
            clearSessionAndRedirectLogin()
            return rejectWithToast('响应数据解密失败：密钥未下发')
          }
          let plainJson: string
          try {
            plainJson = decryptSm4(error.response.data, sm4Key)
          } catch (err) {
            console.error('错误响应国密 SM4-GCM 认证解密失败:', err)
            showMessageOnce('响应数据认证解密失败，请刷新页面后重试')
            return rejectWithToast('响应数据认证解密失败')
          }
          try {
            error.response.data = JSON.parse(plainJson)
          } catch {
            error.response.data = plainJson
          }
        }
      }

      const { status } = error.response
      const text = getErrorMessage(error) || error.message || '请求失败'

      // 🔐 静默排除：如果是初始化会话签名密钥失败，一律静默 Reject 不弹窗
      if (cfg?.url?.includes('/auth/session-sign-init')) {
        return Promise.reject(error)
      }

      if (status === 401) {
        if (isAuthPublicUrl(cfg?.url)) {
          showMessageOnce(text || '认证失败')
        } else {
          // 未认证或 Token 过期时，静默清理 Token 并平滑跳转至登录页，不在页面上弹出多余的红色吐司
          clearSessionAndRedirectLogin()
        }
      } else if (status === 403) {
        // 风控滑块挑战：后端返回 HTTP 403 + X-Risk-Challenge: slide（Axios 进入 error 分支）
        if (
          hasRiskChallengeHeader(error.response.headers) &&
          cfg &&
          !cfg._isRetryChallenge &&
          !cfg.url?.includes('/auth/slider-verify')
        ) {
          return handleRiskChallengeAndRetry(cfg, text || '当前操作触发风控校验，请完成安全验证后重试')
        }
        // SM2 公钥轮换或信封开关切换时后端返回 HTTP 403 + X-Sm2-Key-Expired: 1（Axios 进入 error 分支）
        if (hasSm2KeyExpiredHeader(error.response.headers)) {
          clearSm2PublicKeyCache()
          if (cfg && !cfg._isRetrySm2Key && !cfg.url?.includes('/auth/sm2-public-key')) {
            return retryRequestWithFreshSm2Key(cfg)
          }
          showMessageOnce(text || '安全密钥已更新，请刷新页面后重试')
          markErrorToastShown(error)
          return Promise.reject(error)
        }
        // 🔐 自动静默恢复：签名密钥过期时自动重新协商并发起一次重试
        if (cfg && isSignKeyExpiredMessage(text) && !cfg._isRetrySign && !cfg.url?.includes('/auth/session-sign-init')) {
          return retryRequestWithNewSignKey(cfg)
        }
        if (!cfg?.silent403) {
          showForbiddenOnce(text || '权限不足，无法访问')
        }
      } else if (status === 429) {
        showMessageOnce(text || '操作过于频繁，请稍后再试', 'warning')
      } else {
        showMessageOnce(text)
      }
      markErrorToastShown(error)
    } else {
      showMessageOnce('网络异常，请检查网络连接')
      markErrorToastShown(error)
    }

    return Promise.reject(error)
  },
)

export default service

export type HttpQueryParamValue = string | number | boolean | null | undefined
export type HttpQueryParams = Record<string, HttpQueryParamValue>

export const get = <T = unknown>(url: string, params?: object, config?: AxiosRequestConfig) => {
  return service.get(url, { ...config, params }) as Promise<ApiResult<T>>
}

/** 带安全签名与风控挑战重试的二进制 Blob 下载请求 */
export const getBlob = (url: string, params?: object, config?: AxiosRequestConfig) => {
  return service.get(url, { ...config, params, responseType: 'blob' }) as Promise<AxiosResponse<Blob>>
}

export const post = <T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig & { skipEncrypt?: boolean }) => {
  return service.post(url, data === null ? undefined : data, config) as Promise<ApiResult<T>>
}

export const put = <T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig) => {
  return service.put(url, data === null ? undefined : data, config) as Promise<ApiResult<T>>
}

export const del = <T = unknown>(url: string, config?: AxiosRequestConfig) => {
  return service.delete(url, config) as Promise<ApiResult<T>>
}
