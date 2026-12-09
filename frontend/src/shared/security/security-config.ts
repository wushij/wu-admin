/**
 * 客户端接口安全配置（SM4 加密 / SM2/HMAC-SM3 签名）
 *
 * 【安全加固 P0】密钥材料仅保存在模块闭包内存中，不再写入 SessionStorage/LocalStorage。
 * 页面刷新后内存配置丢失时，由 site store 的 ensureConfigLoaded() 重新调用
 * POST /auth/session-sign-init 获取新的临时会话密钥，无需从本地存储恢复。
 * clientId 为纯内存随机 ID，每次页面加载或登出重置时重新生成，不持久化。
 */
export interface ClientSecurityConfig {
  /** 是否启用接口请求/响应 SM4 加密 */
  sm4EncryptEnabled?: boolean
  /** 是否启用接口 HMAC-SM3 签名（sm2SignEnabled 为历史开关名，实际控制 HMAC-SM3） */
  sm2SignEnabled?: boolean
  sm3SignEnabled?: boolean
  /** 是否启用口令与敏感凭证 SM2 非对称加密传输 */
  sm2EncryptEnabled?: boolean
  /** 服务端下发的 SM2 椭圆公钥（130位Hex或128位Hex） */
  sm2PublicKey?: string
  /** SM4 对称密钥（16 字节），由 session-sign-init 下发，仅存内存 */
  sm4Key?: string
  /** HMAC-SM3 签名 Key，由 session-sign-init 下发，仅存内存 */
  sm3SignKey?: string
}

/** 生成 32 位随机客户端会话 ID（纯内存，不持久化） */
function generateClientId(): string {
  const chars = 'abcdefghijklmnopqrstuvwxyz0123456789'
  const bytes = new Uint8Array(32)
  if (typeof window !== 'undefined' && window.crypto?.getRandomValues) {
    window.crypto.getRandomValues(bytes)
  } else {
    for (let i = 0; i < 32; i++) bytes[i] = Math.floor(Math.random() * 256)
  }
  let id = ''
  for (let i = 0; i < 32; i++) id += chars[bytes[i] % chars.length]
  return id
}

/**
 * 客户端会话级随机 ID（纯内存，不持久化）。
 * 每次页面加载或登出重置时重新生成，用于 X-Client-Id 请求头和 /auth/session-sign-init 接口，
 * 使每个客户端从服务端获取唯一的、有时效的临时签名密钥，并避免 401/被强退后沿用已绑定旧账号的 clientId 触发 403。
 */
let _clientId: string = generateClientId()

/** 内存闭包安全配置（不持久化到任何存储介质） */
let securityConfig: ClientSecurityConfig = {}

/** 获取当前客户端会话 ID（用于 X-Client-Id 请求头与 session-sign-init 接口） */
export function getClientId(): string {
  return _clientId
}

/** 合并更新安全配置（仅更新内存闭包，严禁写入 SessionStorage/LocalStorage） */
export function setSecurityConfig(next: ClientSecurityConfig): void {
  securityConfig = { ...securityConfig, ...next }
  if (next.sm3SignKey || next.sm4Key) {
    sessionSignRetryAfter = 0
  }
}

/** 读取当前安全配置快照 */
export function getSecurityConfig(): Readonly<ClientSecurityConfig> {
  return securityConfig
}

/** 重置安全配置（登出或 401 会话失效时调用） */
export function resetSecurityConfig(): void {
  // 只清除会话密钥，保留签名/加密开关：
  // 开关来自 /auth/config 且 site store 只加载一次，若一并清空，
  // 退出后重新登录会因开关丢失而不再附加 X-Signature，导致后端 403；
  // 同时轮换 clientId，避免 401/被强退未触发后端 releaseOnLogout 时，
  // 跳回登录页继续使用已绑定原账号的 clientId 导致匿名协商 403。
  clearSignKeys()
  _clientId = generateClientId()
}

let refreshTimer: ReturnType<typeof setTimeout> | null = null

function stopHeartbeatTimer(): void {
  if (refreshTimer) {
    clearTimeout(refreshTimer)
    refreshTimer = null
  }
}

export interface SessionSignInitResponse {
  data?: {
    enabled?: boolean
    sm3SignKey?: string
    sm4Key?: string
  }
}

export interface SessionSignHttpClient {
  post(
    url: string,
    data?: unknown,
    config?: { params?: Record<string, string> },
  ): Promise<SessionSignInitResponse>
}

function startHeartbeatTimer(axiosInstance: SessionSignHttpClient): void {
  stopHeartbeatTimer()
  // 每 20 分钟自动静默续期一次签名密钥，防止 Redis Key（120分钟）过期；
  // 注意：续期前严禁先调用 clearSignKeys() 清空内存密钥，否则并发中的在途请求返回时会因 !sm4Key 被误踢下线。
  refreshTimer = setTimeout(() => {
    refreshSessionSignKey(axiosInstance).catch(() => {})
  }, 20 * 60 * 1000)
}

/** 后台无感续期会话密钥：不清空现有内存密钥，协商成功后原地覆盖并重启定时器 */
async function refreshSessionSignKey(axiosInstance: SessionSignHttpClient): Promise<void> {
  try {
    const res = await axiosInstance.post('/auth/session-sign-init', undefined, {
      params: { clientId: getClientId() },
    })
    if (res.data?.enabled) {
      setSecurityConfig({
        sm3SignKey: res.data.sm3SignKey,
        sm4Key: res.data.sm4Key,
      })
      sessionSignPromise = Promise.resolve(res)
      startHeartbeatTimer(axiosInstance)
    }
  } catch {
    // 后台保活失败时保留旧密钥直到真正到期，不强行清空引发在途请求异常；等 60 秒后再试
    refreshTimer = setTimeout(() => {
      refreshSessionSignKey(axiosInstance).catch(() => {})
    }, 60 * 1000)
  }
}

/**
 * 仅清除会话密钥材料（签名密钥失效自愈时调用）。
 * 保留签名/加密开关，并清空 Promise 缓存，允许 requestSessionSignKey 重新发起协商。
 */
export function clearSignKeys(): void {
  stopHeartbeatTimer()
  securityConfig = {
    sm4EncryptEnabled: securityConfig.sm4EncryptEnabled,
    sm3SignEnabled: securityConfig.sm3SignEnabled,
    sm2SignEnabled: securityConfig.sm2SignEnabled,
    sm2EncryptEnabled: securityConfig.sm2EncryptEnabled,
    sm2PublicKey: securityConfig.sm2PublicKey,
  }
  // 同时清空 Promise 缓存与失败冷却，确保下次调用可立即重新获取新密钥
  sessionSignPromise = null
  sessionSignRetryAfter = 0
  sessionSignLastFailureKind = null
}

let sessionSignPromise: Promise<SessionSignInitResponse | null> | null = null
/** 初始化失败后的冷却截止时间：未登录/无凭证时避免每个请求都打一次 session-sign-init */
let sessionSignRetryAfter = 0
let sessionSignLastFailureKind: 'auth' | 'transient' | null = null
const SESSION_SIGN_AUTH_BACKOFF_MS = 30_000
/** 网络/5xx 临时抖动不加长冷却，仅靠并发锁去重，保证网络恢复即可立即重试 */
const SESSION_SIGN_TRANSIENT_BACKOFF_MS = 0

/**
 * 判断会话密钥初始化失败是否属于明确的「鉴权/会话无效」（401/400缺人机凭证/403归属不匹配）。
 * 网络超时、断网、5xx、429 限流等临时抖动返回 false，绝不能触发清会话踢人下线。
 */
export function isSessionAuthFailureError(err: unknown): boolean {
  if (!err || typeof err !== 'object') return false
  const record = err as {
    isSessionAuthFailure?: boolean
    statusCode?: number
    code?: unknown
    message?: string
    response?: { status?: number; statusCode?: number; data?: { code?: number; message?: string } }
  }
  if (typeof record.isSessionAuthFailure === 'boolean') {
    return record.isSessionAuthFailure
  }
  const status =
    record.response?.status
    ?? record.response?.statusCode
    ?? record.statusCode
    ?? record.response?.data?.code
  if (typeof status === 'number') {
    if (status === 401 || status === 400 || status === 403) return true
    if (status >= 500 || status === 429) return false
  }
  const msg = record.response?.data?.message || record.message || ''
  if (
    msg.includes('401')
    || msg.includes('403')
    || msg.includes('400')
    || msg.includes('登录已过期')
    || msg.includes('未登录')
    || msg.includes('具备登录态')
    || msg.includes('人机校验')
    || msg.includes('会话标识')
    || msg.includes('安全会话已失效')
  ) {
    return true
  }
  return false
}

/**
 * 请求初始化会话签名密钥。
 *
 * 修复竞态 bug：
 * - 成功后不再在 finally 里清空 sessionSignPromise，而是保持为已 resolved 的 Promise 缓存。
 * - 任何后续调用直接返回缓存，不会重复发 session-sign-init 请求，不会覆盖 Redis 里的密钥。
 * - 失败时才清空 Promise，允许下次重试。
 * - resetSecurityConfig（登出）时一并清空，保证下次登录重新初始化。
 */
export function requestSessionSignKey(
  axiosInstance: SessionSignHttpClient,
): Promise<SessionSignInitResponse | null> {
  // 快速返回：密钥已在内存，无需再请求
  const existing = securityConfig
  if (existing.sm3SignKey || existing.sm4Key) {
    return sessionSignPromise ?? Promise.resolve(null)
  }

  // 失败冷却期内直接拒绝，避免未登录或缺少人机凭证时刷屏式请求
  if (Date.now() < sessionSignRetryAfter) {
    const backoffErr = Object.assign(new Error('会话密钥初始化失败，请稍后重试'), {
      isSessionAuthFailure: sessionSignLastFailureKind === 'auth',
    })
    return Promise.reject(backoffErr)
  }

  // Promise 锁：正在请求中，复用同一个 Promise，防止并发多次
  if (sessionSignPromise) {
    return sessionSignPromise
  }

  sessionSignPromise = (async () => {
    try {
      const res = await axiosInstance.post('/auth/session-sign-init', undefined, {
        params: { clientId: getClientId() }
      })
      if (res.data?.enabled) {
        setSecurityConfig({
          sm3SignKey: res.data.sm3SignKey,
          sm4Key: res.data.sm4Key,
        })
        startHeartbeatTimer(axiosInstance)
      }
      sessionSignRetryAfter = 0
      sessionSignLastFailureKind = null
      // 成功后不清空 Promise，保持为已 resolved 的缓存，防止后续调用重复发请求
      return res
    } catch (err) {
      // 失败时清空 Promise，允许冷却期后重试；网络/5xx 抖动仅做极短退避，不长时锁死
      sessionSignPromise = null
      const isAuthFailure = isSessionAuthFailureError(err)
      sessionSignLastFailureKind = isAuthFailure ? 'auth' : 'transient'
      sessionSignRetryAfter =
        Date.now() + (isAuthFailure ? SESSION_SIGN_AUTH_BACKOFF_MS : SESSION_SIGN_TRANSIENT_BACKOFF_MS)
      stopHeartbeatTimer()
      throw err
    }
  })()

  return sessionSignPromise
}
