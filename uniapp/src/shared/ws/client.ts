import { getToken } from '@/shared/security/token'
import { resolveApiBaseUrl } from '@/shared/http/api-base'
import http from '@/shared/http/client'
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
let connecting = false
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

/** 解析入站消息：已启用加密的连接拒收明文帧；未启用加密时明文原样返回 */
function decodeIncoming(raw: string): string | null {
  if (!raw) return null
  const trimmed = raw.trim()
  if (!trimmed.startsWith('{')) {
    return sessionSm4Key ? null : raw
  }
  let parsed: { enc?: string; data?: string }
  try {
    parsed = JSON.parse(trimmed)
  } catch {
    return sessionSm4Key ? null : raw
  }
  if (parsed?.enc !== ENVELOPE_ENC) {
    // 已绑定会话密钥的连接强制拒收明文降级帧
    return sessionSm4Key ? null : raw
  }
  if (!sessionSm4Key) return null
  try {
    return decryptSm4(String(parsed.data || ''), sessionSm4Key)
  } catch {
    return null
  }
}

/** 组装出站消息：已启用会话密钥时强制加密为信封，加密失败返回 null（绝不降级明文） */
function encodeOutgoing(payload: Record<string, unknown>): string | null {
  const json = JSON.stringify(payload)
  if (!sessionSm4Key) return json
  try {
    return JSON.stringify({ enc: ENVELOPE_ENC, data: encryptSm4(json, sessionSm4Key) })
  } catch (err) {
    console.error('[WS] 出站消息 SM4-GCM 加密失败，已中止发送（禁止降级明文）:', err)
    return null
  }
}

/**
 * 向服务端申请 30 秒一次性 WebSocket 握手票据（彻底替代 URL Query 暴露长期 Token）。
 */
async function fetchWsTicket(): Promise<string | null> {
  try {
    const res = (await http.post('/auth/ws-ticket')) as unknown as {
      data?: { ticket?: string }
      ticket?: string
    }
    const ticket = res?.data?.ticket ?? res?.ticket
    return typeof ticket === 'string' && ticket.length > 0 ? ticket : null
  } catch {
    return null
  }
}

/**
 * 组装 WebSocket 握手地址（纯函数，便于跨端单元测试校验协议转换与查询参数）。
 * 注意：正则 /^https?:/i 匹配出的前缀含末尾冒号（如 "https:"），替换目标必须保留冒号。
 */
export function buildWsUrl(base: string, ticket: string, clientId?: string): string {
  let url =
    base.replace(/^https?:/i, (m) => (m.toLowerCase() === 'https:' ? 'wss:' : 'ws:')) +
    '/ws/message'

  // #ifdef H5
  if (base.startsWith('/')) {
    const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
    url = `${proto}//${window.location.host}${base}/ws/message`
  }
  // #endif

  const params: string[] = [`ticket=${encodeURIComponent(ticket)}`]
  if (clientId) {
    params.push(`clientId=${encodeURIComponent(clientId)}`)
  }
  const sep = url.includes('?') ? '&' : '?'
  return `${url}${sep}${params.join('&')}`
}

function getWsUrl(ticket: string): string {
  return buildWsUrl(resolveApiBaseUrl(), ticket, getClientId())
}

export function connectMessageWebSocket(): void {
  if (socketTask || connecting) return
  const token = getToken()
  if (!token) return

  const securityConfig = getSecurityConfig()
  const currentKey = securityConfig.sm4Key || null
  const encryptRequired = securityConfig.sm4EncryptEnabled !== false
  // 加密开启但密钥尚未就绪时短暂等待；超时后中止建连，严禁降级建立明文通道
  if (encryptRequired && !currentKey) {
    if (keyWaitAttempts < 20) {
      keyWaitAttempts += 1
      if (reconnectTimer) {
        clearTimeout(reconnectTimer)
      }
      reconnectTimer = setTimeout(() => connectMessageWebSocket(), 500)
    } else {
      keyWaitAttempts = 0
      console.warn('[WS] 会话 SM4 密钥等待超时，已中止明文降级建连')
    }
    return
  }
  keyWaitAttempts = 0
  connecting = true

  void (async () => {
    const ticket = await fetchWsTicket()
    connecting = false
    if (!ticket) {
      scheduleReconnect()
      return
    }
    if (socketTask || !getToken()) {
      return
    }

    const latestKey = getSecurityConfig().sm4Key || currentKey
    if (encryptRequired && !latestKey) {
      scheduleReconnect()
      return
    }

    // 统一通过一次性 ticket 鉴权，不再在 URL Query 中暴露长期 Authorization Token
    socketTask = uni.connectSocket({
      url: getWsUrl(ticket),
      complete: () => {},
    })
    // 连接建立时固定密钥，避免连接期间安全配置续期导致两端密钥错配
    sessionSm4Key = latestKey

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
  })()
}

export function disconnectMessageWebSocket(): void {
  stopHeartbeat()
  if (reconnectTimer) {
    clearTimeout(reconnectTimer)
    reconnectTimer = null
  }
  connecting = false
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
  if (!socketTask) return
  const encoded = encodeOutgoing(payload)
  if (!encoded) return
  socketTask.send({ data: encoded })
}

function sendPing(): void {
  if (!socketTask) return
  const encoded = encodeOutgoing({ type: 'ping' })
  if (!encoded) return
  try {
    socketTask.send({ data: encoded })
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
    // 尝试按当前会话密钥发送加密探测帧；若失败 forceReconnect 会清理并重建
    const probe = encodeOutgoing({ type: 'ping' })
    if (!probe) {
      forceReconnect()
      return
    }
    try {
      socketTask.send({ data: probe })
    } catch {
      forceReconnect()
    }
    return
  }
  connectMessageWebSocket()
}
