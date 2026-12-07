import { getToken } from '@/shared/security/token'
import { resolveApiBaseUrl } from '@/shared/http/api-base'
import { getClientId, getSecurityConfig } from '@/shared/security/security-config'
import { decryptSm4, encryptSm4 } from '@/shared/security/crypto'

export type WsMessageType =
  | 'notice'
  | 'chat'
  | 'groupChat'
  | 'groupAnnouncement'
  | 'typing'
  | 'presence'
  | 'ping'
  | 'pong'
  | string

export interface WsPushMessage {
  type: WsMessageType
  title?: string
  content?: string
  time?: number | string
  senderId?: number
  senderName?: string
  senderAvatar?: string
  receiverId?: number
  groupId?: number
  groupName?: string
  announcement?: string
  msgType?: number
  fromUserId?: number
  active?: boolean
  userId?: number
  online?: boolean
  atMe?: boolean
  recall?: boolean
  messageId?: number
  id?: number
  announceId?: number
}

type WsHandler = (msg: WsPushMessage) => void

let socketTask: UniApp.SocketTask | null = null
let reconnectTimer: ReturnType<typeof setTimeout> | null = null
let heartbeatTimer: ReturnType<typeof setInterval> | null = null
let reconnectAttempts = 0
/** 等待会话密钥就绪的重试次数：避免在 session-sign-init 完成前建立明文连接 */
let keyWaitAttempts = 0
/**
 * 连接级会话 SM4 密钥：建立连接时固定，连接期间不随安全配置续期而变化，
 * 保证与后端握手时从 Redis 读取的密钥一致；重连时重新取。
 */
let sessionSm4Key: string | null = null
const handlers = new Set<WsHandler>()

/** 与后端 WebSocketCryptoSupport 约定的信封协议标识 */
const ENVELOPE_ENC = 'SM4-GCM'

function appendClientId(url: string): string {
  const clientId = getClientId()
  if (!clientId) return url
  const sep = url.includes('?') ? '&' : '?'
  return `${url}${sep}clientId=${encodeURIComponent(clientId)}`
}

/** 解析入站消息：信封消息解密；明文原样返回；信封解密失败返回 null（丢弃） */
function decodeIncoming(raw: string): string | null {
  if (!raw) return raw
  const trimmed = raw.trim()
  if (!trimmed.startsWith('{')) return raw
  let parsed: { enc?: string; data?: string }
  try {
    parsed = JSON.parse(trimmed)
  } catch {
    return raw
  }
  if (parsed?.enc !== ENVELOPE_ENC) return raw
  if (!sessionSm4Key) return null
  try {
    return decryptSm4(String(parsed.data || ''), sessionSm4Key)
  } catch {
    return null
  }
}

/** 组装出站消息：有会话密钥时加密为信封，否则明文 */
function encodeOutgoing(payload: Record<string, unknown>): string {
  const json = JSON.stringify(payload)
  if (!sessionSm4Key) return json
  try {
    return JSON.stringify({ enc: ENVELOPE_ENC, data: encryptSm4(json, sessionSm4Key) })
  } catch {
    return json
  }
}

function appendToken(url: string, token: string): string {
  if (!token) return url
  const sep = url.includes('?') ? '&' : '?'
  return `${url}${sep}Authorization=${encodeURIComponent(token)}`
}

function getWsUrl(): string {
  const base = resolveApiBaseUrl()
  const token = getToken()
  let url: string

  // #ifdef H5
  if (base.startsWith('/')) {
    const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
    url = `${proto}//${window.location.host}${base}/ws/message`
  } else {
    url = base.replace(/^https?:/, (m) => (m === 'https' ? 'wss' : 'ws')) + '/ws/message'
  }
  // H5 浏览器 WebSocket 无法自定义 Header，须通过 URL 传 Token
  return appendToken(url, token)
  // #endif

  url = base.replace(/^https?:/, (m) => (m === 'https' ? 'wss' : 'ws')) + '/ws/message'
  // #ifdef MP-WEIXIN
  return appendToken(url, token)
  // #endif
  return url
}

export function connectMessageWebSocket(): void {
  if (socketTask) return
  const token = getToken()
  if (!token) return

  const securityConfig = getSecurityConfig()
  const currentKey = securityConfig.sm4Key || null
  const encryptRequired = securityConfig.sm4EncryptEnabled !== false
  // 加密开启但密钥尚未就绪时短暂等待，避免建立明文连接；加密关闭则直接明文连接
  if (encryptRequired && !currentKey && keyWaitAttempts < 20) {
    keyWaitAttempts += 1
    if (reconnectTimer) {
      clearTimeout(reconnectTimer)
    }
    reconnectTimer = setTimeout(() => connectMessageWebSocket(), 500)
    return
  }
  keyWaitAttempts = 0

  socketTask = uni.connectSocket({
    url: appendClientId(getWsUrl()),
    header: { Authorization: token },
    complete: () => {},
  })
  // 连接建立时固定密钥，避免连接期间安全配置续期导致两端密钥错配
  sessionSm4Key = currentKey

  socketTask.onOpen(() => {
    reconnectAttempts = 0
    startHeartbeat()
  })

  socketTask.onMessage((res) => {
    const plain = decodeIncoming(res.data as string)
    if (!plain) return
    try {
      const data = JSON.parse(plain) as WsPushMessage
      if (data.type === 'pong') return
      handlers.forEach((fn) => fn(data))
    } catch {
      /* ignore malformed payload */
    }
  })

  socketTask.onClose(() => {
    stopHeartbeat()
    socketTask = null
    scheduleReconnect()
  })

  socketTask.onError(() => {
    socketTask?.close({})
    socketTask = null
  })
}

export function disconnectMessageWebSocket(): void {
  stopHeartbeat()
  if (reconnectTimer) {
    clearTimeout(reconnectTimer)
    reconnectTimer = null
  }
  reconnectAttempts = 99
  sessionSm4Key = null
  keyWaitAttempts = 0
  socketTask?.close({})
  socketTask = null
}

export function onMessageWebSocket(handler: WsHandler): () => void {
  handlers.add(handler)
  return () => handlers.delete(handler)
}

export function sendMessageWebSocket(payload: Record<string, unknown>): void {
  socketTask?.send({ data: encodeOutgoing(payload) })
}

function sendPing(): void {
  if (!socketTask) return
  try {
    socketTask.send({ data: encodeOutgoing({ type: 'ping' }) })
  } catch {
    // 连接已死但 onClose/onError 未被 OS 触发，强制清理并重建
    forceReconnect()
  }
}

function startHeartbeat(): void {
  stopHeartbeat()
  heartbeatTimer = setInterval(sendPing, 25000)
}

function stopHeartbeat(): void {
  if (heartbeatTimer) {
    clearInterval(heartbeatTimer)
    heartbeatTimer = null
  }
}

function scheduleReconnect(): void {
  if (reconnectAttempts >= 5) return
  reconnectAttempts += 1
  reconnectTimer = setTimeout(() => connectMessageWebSocket(), 3000)
}

/** 强制关闭当前连接（可能已死）并立即重建，跳过退避限制 */
function forceReconnect(): void {
  stopHeartbeat()
  if (reconnectTimer) {
    clearTimeout(reconnectTimer)
    reconnectTimer = null
  }
  const dead = socketTask
  socketTask = null
  if (dead) {
    try { dead.close({}) } catch { /* already dead */ }
  }
  reconnectAttempts = 0
  connectMessageWebSocket()
}

/** 前台恢复或网络恢复时主动重连（重置退避计数，并探测连接是否真正存活） */
export function ensureMessageWebSocketConnected(): void {
  reconnectAttempts = 0
  if (reconnectTimer) {
    clearTimeout(reconnectTimer)
    reconnectTimer = null
  }
  if (socketTask) {
    // socketTask 存在不代表连接仍存活（移动端 OS 可能在后台静默杀掉 TCP），
    // 尝试发送探测帧；若失败 forceReconnect 会清理并重建
    try {
      socketTask.send({ data: JSON.stringify({ type: 'ping' }) })
    } catch {
      forceReconnect()
    }
    return
  }
  connectMessageWebSocket()
}
