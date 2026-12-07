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
import { getSecurityConfig, getClientId, requestSessionSignKey, clearSignKeys } from '@/shared/security/security-config'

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

/** 公开认证接口（登录 Cookie 写入前不依赖会话，也无需会话签名密钥） */
const AUTH_PUBLIC_SUFFIXES = [
  '/auth/login',
  '/auth/register',
  '/auth/captcha',
  '/auth/config',
  '/auth/sms-code',
  '/auth/sms-code/verify',
  '/auth/email-code',
  '/auth/forgot-password/check',
  '/auth/forgot-password/sms-code',
  '/auth/forgot-password/reset',
  '/auth/slider-challenge',
  '/auth/slider-verify',
  '/auth/session-sign-init',
  '/auth/info',
  '/auth/logout',
]

function isAuthPublicUrl(url?: string): boolean {
  if (!url) return false
  const path = url.split('?')[0]
  return AUTH_PUBLIC_SUFFIXES.some((suffix) => path === suffix || path.endsWith(suffix))
}

/** 是否已有登录态（用于避免未登录时反复请求会话密钥） */
function isLoggedIn(): boolean {
  try {
    return httpCallbacks.isLoggedIn?.() ?? false
  } catch {
    return false
  }
}

const service: AxiosInstance = axios.create({
  baseURL: '/api',
  timeout: 15000,
  withCredentials: true,
  headers: {
    'Content-Type': 'application/json;charset=UTF-8',
  },
})

function isSignKeyExpiredMessage(text?: string): boolean {
  if (!text) return false
  return text.includes('签名密钥') || text.includes('签名验证失败') || text.includes('X-Signature')
}

type CustomAxiosRequestConfig = InternalAxiosRequestConfig & {
  silent403?: boolean
  _rawBody?: unknown
  _isRetrySign?: boolean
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
  // ---- 支付与商户私钥配置：防中间人窃取私钥及防重放篡改 ----
  '/system/config-group/payment',
  '/system/config-group/test-payment',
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
  if (config.params && typeof config.params === 'object') {
    const queryParts: string[] = []
    Object.entries(config.params).forEach(([key, val]) => {
      if (val !== undefined && val !== null) {
        queryParts.push(`${encodeURIComponent(key)}=${encodeURIComponent(String(val))}`)
      }
    })
    const qs = queryParts.join('&')
    if (qs) {
      fullPath += (fullPath.includes('?') ? '&' : '?') + qs
    }
  }
  try {
    fullPath = decodeURIComponent(fullPath)
  } catch {
    /* 保留原始编码 */
  }
  return fullPath
}

/**
 * 尝试用模式 B 信封加密请求体。
 *
 * <p>任一环节失败（公钥缺失、SM2 加密异常）都返回 null，
 * 由调用方降级到模式 A，确保登录链路不会因信封问题而完全不可用。</p>
 */
async function trySealWithEnvelope(
  config: CustomAxiosRequestConfig,
  timestamp: string,
  nonce: string,
): Promise<SealedRequest | null> {
  try {
    const keyInfo = await ensureSm2PublicKey()
    if (!keyInfo || !keyInfo.enabled || !keyInfo.publicKey) {
      return null
    }
    const plainStr = typeof config.data === 'string' ? config.data : JSON.stringify(config.data)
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
    console.warn('[SM2 信封] 加密失败，降级为会话密钥模式:', err)
    return null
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
  const isSignEnabled = (secConfig.sm3SignEnabled || secConfig.sm2SignEnabled) && secConfig.sm3SignKey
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

async function retryRequestWithNewSignKey(cfg: CustomAxiosRequestConfig): Promise<AxiosResponse> {
  cfg._isRetrySign = true
  clearSignKeys()
  try {
    await requestSessionSignKey(service)
    if (cfg._rawBody !== undefined) {
      cfg.data = cfg._rawBody
    }
    return service(cfg)
  } catch (err) {
    return Promise.reject(err)
  }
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
    } catch {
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

    // 竞态保护：针对一般业务请求，若密钥还未获取，主动触发并等待单例密钥获取
    if (
      !isAuthPublicUrl(config.url) &&
      !config.url?.includes('/auth/session-sign-init') &&
      !config.url?.includes('/auth/logout')
    ) {
      const currentSec = getSecurityConfig()
      if (!currentSec.sm3SignKey && !currentSec.sm4Key && isLoggedIn()) {
        try {
          await requestSessionSignKey(service)
        } catch {
          /* 忽略异常 */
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

    // 模式 B：高危路径优先走 SM2 数字信封（每请求一次性密钥）。
    // 未拿到公钥或加密失败时自动降级到模式 A，保证登录链路不会因信封异常而中断。
    if (shouldUseEnvelope(config.url, config.method) && !isFormData && config.data) {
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

    if (secConfig.sm4EncryptEnabled && secConfig.sm4Key) {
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
  (error) => {
    console.error('请求错误:', error)
    return Promise.reject(error)
  },
)

service.interceptors.response.use(
  (response: AxiosResponse) => {
    const secConfig = getSecurityConfig()
    // 仅信任后端明确声明的加密响应头，不再根据响应体形态猜测，避免把明文误判为密文
    const payloadType = response?.headers?.['x-encrypted-payload']
    const isSm2EnvelopeResponse =
      typeof payloadType === 'string' && payloadType.toUpperCase() === SM2_ENVELOPE_PROTOCOL
    const isEncrypted = response?.headers?.['x-encrypted'] === '1'
      || (typeof payloadType === 'string' && payloadType.toUpperCase() === 'SM4-GCM')
      || isSm2EnvelopeResponse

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

    const cfg = response.config as InternalAxiosRequestConfig & { silent403?: boolean; _isRetrySign?: boolean }
    const text = resolveBodyMessage(message)

    if (code === 401) {
      if (isAuthPublicUrl(cfg.url)) {
        showMessageOnce(text || '认证失败')
        return rejectWithToast(text || '认证失败')
      }
      // 并发请求只提示一次，避免整屏都是“登录已过期”
      showMessageOnce('登录已过期，请重新登录')
      clearSessionAndRedirectLogin()
      return rejectWithToast(text || '未授权')
    }

    if (code === 403) {
      // 🔐 自动静默恢复：签名密钥过期时自动重新协商并发起一次重试
      if (isSignKeyExpiredMessage(text) && !cfg._isRetrySign && !cfg.url?.includes('/auth/session-sign-init')) {
        return retryRequestWithNewSignKey(cfg)
      }
      // SM2 密钥版本失效：清空公钥缓存，提示用户刷新后重试
      if (response?.headers?.['x-sm2-key-expired'] === '1') {
        clearSm2PublicKeyCache()
        showMessageOnce(text || '安全密钥已更新，请刷新页面后重试')
        return rejectWithToast(text || '安全密钥已更新，请刷新页面后重试')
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
      return Promise.reject(new Error(text || '获取签名密钥失败'))
    }

    showMessageOnce(text)
    return rejectWithToast(text)
  },
  (error) => {
    console.error('响应错误:', error)

    const cfg = error.config as InternalAxiosRequestConfig & { silent403?: boolean; _isRetrySign?: boolean }

    // 401 必须优先于解密处理：会话失效时响应通常仍带加密头，
    // 若先走解密分支，并发请求会同时弹“凭据缺失”，把页面刷满重复提示。
    if (error.response?.status === 401 && !isAuthPublicUrl(cfg?.url)) {
      showMessageOnce('登录已过期，请重新登录')
      clearSessionAndRedirectLogin()
      markErrorToastShown(error)
      return Promise.reject(error)
    }

    if (error.response) {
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
        // 🔐 自动静默恢复：签名密钥过期时自动重新协商并发起一次重试
        if (isSignKeyExpiredMessage(text) && !cfg?._isRetrySign && !cfg?.url?.includes('/auth/session-sign-init')) {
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

export const post = <T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig) => {
  return service.post(url, data === null ? undefined : data, config) as Promise<ApiResult<T>>
}

export const put = <T = unknown>(url: string, data?: unknown, config?: AxiosRequestConfig) => {
  return service.put(url, data === null ? undefined : data, config) as Promise<ApiResult<T>>
}

export const del = <T = unknown>(url: string, config?: AxiosRequestConfig) => {
  return service.delete(url, config) as Promise<ApiResult<T>>
}
