/**
 * 移动端接口安全配置（SM4 加密 / SM2/HMAC-SM3 签名）
 *
 * 【安全加固 P0 - 移动端】密钥材料仅保存在模块闭包内存中。
 * 原方案使用 uni.setStorageSync 持久化密钥，等价于写入 H5 LocalStorage，
 * 跨会话永久存在，是比 PC 端 SessionStorage 更严重的漏洞，本次已全部移除。
 *
 * 应用冷启动时由 app store 的 loadPublicConfig() 重新调用
 * POST /auth/session-sign-init 获取新的临时会话密钥。
 */
import type { LuchRequestInstance } from 'luch-request'

export interface ClientSecurityConfig {
  /** 是否启用接口请求/响应 SM4 加密 */
  sm4EncryptEnabled?: boolean
  /** 是否启用接口 HMAC-SM3 签名（sm2SignEnabled 为历史开关名，实际控制 HMAC-SM3） */
  sm2SignEnabled?: boolean
  sm3SignEnabled?: boolean
  /** 是否启用登录/注册等高敏感场景 SM2 非对称加密传输口令 */
  sm2EncryptEnabled?: boolean
  /** 后端下发的系统 SM2 公钥（Hex 格式） */
  sm2PublicKey?: string
  /** SM4 对称密钥（16 字节），由 session-sign-init 下发，仅存内存 */
  sm4Key?: string
  /** HMAC-SM3 签名 Key，由 session-sign-init 下发，仅存内存 */
  sm3SignKey?: string
}

/** 生成 32 位随机移动端会话 ID（纯内存，不持久化） */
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
 * 移动端会话级随机 ID（纯内存，不持久化）。
 * 每次冷启动或登出重置时重新生成，用于 X-Client-Id 请求头和 /auth/session-sign-init 接口，
 * 避免 401/被踢回登录页后沿用已绑定旧账号的 clientId 导致匿名协商 403。
 */
let _clientId: string = generateClientId()

/** 内存闭包安全配置（不持久化到任何存储介质，包括 uni.setStorageSync） */
let securityConfig: ClientSecurityConfig = {}

/** 获取当前移动端会话 ID（用于 X-Client-Id 请求头与 session-sign-init 接口） */
export function getClientId(): string {
  return _clientId
}

/** 合并更新安全配置（仅更新内存闭包，严禁写入 uni.setStorageSync/LocalStorage） */
export function setSecurityConfig(next: ClientSecurityConfig): void {
  securityConfig = { ...securityConfig, ...next }
  if (next.sm3SignKey || next.sm4Key) {
    sessionSignRetryAfter = 0
    sessionSignLastFailureKind = null
  }
}

/** 读取当前安全配置快照 */
export function getSecurityConfig(): Readonly<ClientSecurityConfig> {
  return securityConfig
}

/** 重置安全配置（登出或 401 会话失效时调用） */
export function resetSecurityConfig(): void {
  // 只清除会话密钥，保留签名/加密开关：
  // 开关来自 /auth/config 且只加载一次，若一并清空，
  // 退出后重新登录会因开关丢失而不再附加 X-Signature，导致后端 403；
  // 同时轮换 clientId，避免 401 被踢未触发后端 releaseOnLogout 时，
  // 跳回登录页沿用已绑定旧账号的 clientId 触发匿名协商 403。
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

function startHeartbeatTimer(httpInstance: LuchRequestInstance): void {
  stopHeartbeatTimer()
  // 每 20 分钟自动静默续期一次签名密钥，防止 Redis Key 过期；
  // 续期期间不预先清空内存密钥，避免与在途 encrypted 响应并发冲突误踢登录。
  refreshTimer = setTimeout(() => {
    void refreshSessionSignKey(httpInstance)
  }, 20 * 60 * 1000)
}

async function refreshSessionSignKey(httpInstance: LuchRequestInstance): Promise<void> {
  try {
    const res = (await httpInstance.post(
      '/auth/session-sign-init',
      undefined,
      {
        params: { clientId: getClientId() },
        skipEncrypt: true,
      } as unknown as Parameters<LuchRequestInstance['post']>[2],
    )) as unknown as {
      data?: SessionSignPayload
      enabled?: boolean
      sm3SignKey?: string
      sm4Key?: string
    }
    const payload = res?.data ?? res
    if (payload?.enabled) {
      setSecurityConfig({
        sm3SignKey: payload.sm3SignKey,
        sm4Key: payload.sm4Key,
      })
      sessionSignPromise = Promise.resolve(res)
      startHeartbeatTimer(httpInstance)
    }
  } catch {
    // 保活失败不清理在用密钥，延后重试，交由真实过期时的 403 自愈兜底
    refreshTimer = setTimeout(() => {
      void refreshSessionSignKey(httpInstance)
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
  // 同时清空 Promise 缓存，确保下次调用可重新获取新密钥
  sessionSignPromise = null
  sessionSignRetryAfter = 0
  sessionSignLastFailureKind = null
}

let sessionSignPromise: Promise<unknown> | null = null
/** 初始化失败后的冷却截止时间：未登录/缺人机凭证时避免每个请求都打一次 session-sign-init */
let sessionSignRetryAfter = 0
let sessionSignLastFailureKind: 'auth' | 'transient' | null = null
const SESSION_SIGN_AUTH_BACKOFF_MS = 30_000
/** 网络/5xx 临时抖动不加长冷却，仅靠并发锁去重，保证网络恢复即可立即重试 */
const SESSION_SIGN_TRANSIENT_BACKOFF_MS = 0

/**
 * 判断移动端会话密钥初始化失败是否属于明确的「鉴权/会话无效」（401/400缺人机凭证/403归属不匹配）。
 * 网络超时、断网、5xx、429 限流等临时抖动返回 false，避免误删本地 Token 踢用户下线。
 */
export function isSessionAuthFailureError(err: unknown): boolean {
  if (!err || typeof err !== 'object') return false
  const record = err as {
    isSessionAuthFailure?: boolean
    statusCode?: number
    message?: string
    data?: { code?: number; message?: string; msg?: string }
    response?: { status?: number; statusCode?: number; data?: { code?: number; message?: string; msg?: string } }
  }
  if (typeof record.isSessionAuthFailure === 'boolean') {
    return record.isSessionAuthFailure
  }
  const status =
    record.statusCode
    ?? record.response?.statusCode
    ?? record.response?.status
    ?? record.data?.code
    ?? record.response?.data?.code
  if (typeof status === 'number') {
    if (status === 401 || status === 400 || status === 403) return true
    if (status >= 500 || status === 429) return false
  }
  const msg = record.data?.message || record.data?.msg || record.response?.data?.message || record.message || ''
  if (
    msg.includes('401')
    || msg.includes('403')
    || msg.includes('400')
    || msg.includes('登录已过期')
    || msg.includes('未登录')
    || msg.includes('具备登录态')
    || msg.includes('人机校验')
    || msg.includes('会话标识')
    || msg.includes('权限不足')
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
 * - 成功后不清空 sessionSignPromise，保持为已 resolved 的 Promise 缓存。
 * - 后续调用直接返回缓存，不会重复发 session-sign-init，不会覆盖 Redis 里的密钥。
 * - 失败时清空 Promise，允许下次重试。
 * - 失败后进入 30 秒冷却，避免未登录或缺人机凭证时刷屏请求。
 * - resetSecurityConfig（登出）时一并清空，保证下次登录重新初始化。
 */
export interface SessionSignPayload {
  enabled?: boolean
  sm3SignKey?: string
  sm4Key?: string
  /** 临时密钥有效期（分钟） */
  ttlMinutes?: number
  /** 临时密钥有效期（小时） */
  ttlHours?: number
}

export function requestSessionSignKey(httpInstance: LuchRequestInstance): Promise<unknown> {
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
      const res = (await httpInstance.post(
        '/auth/session-sign-init',
        undefined,
        {
          params: { clientId: getClientId() },
          // 该接口的职责就是更换会话密钥，跳过旧密钥加密，避免与服务端新下发的密钥产生时序竞争
          skipEncrypt: true,
        } as unknown as Parameters<LuchRequestInstance['post']>[2],
      )) as unknown as {
        data?: SessionSignPayload
        enabled?: boolean
        sm3SignKey?: string
        sm4Key?: string
      }
      const payload = res?.data ?? res
      if (payload?.enabled) {
        setSecurityConfig({
          sm3SignKey: payload.sm3SignKey,
          sm4Key: payload.sm4Key,
        })
        startHeartbeatTimer(httpInstance)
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

/** 供拦截器或其它地方判断当前是否正在加载密钥 */
export function isSessionInitializing(): boolean {
  return sessionSignPromise !== null
}

/** 供拦截器或其它地方等待当前正在进行的密钥初始化 */
export async function waitSessionInitialized(): Promise<void> {
  if (sessionSignPromise) {
    try {
      await sessionSignPromise
    } catch {
      /* 忽略 */
    }
  }
}

