import { getClientId, getSecurityConfig } from '@/shared/security/security-config'
import { decryptSm4, encryptSm4 } from '@/shared/security/crypto'
import request from '@/shared/http/request'

export type WsMessageType = 'notice' | 'chat' | 'groupChat' | 'groupAnnouncement' | 'typing' | 'presence' | 'ping' | 'pong' | string

export interface WsPushMessage {
  type: WsMessageType
  title?: string
  content?: string
  time?: number | string
  senderId?: number
  senderName?: string
  senderAvatar?: string
  groupId?: number
  groupName?: string
  /** 群公告全文（groupAnnouncement 推送） */
  announcement?: string
  msgType?: number
  fromUserId?: number
  /** typing 事件：false 表示对方已停止输入（如已发送消息） */
  active?: boolean
  userId?: number
  online?: boolean
  atMe?: boolean
  mentionIds?: number[]
  recall?: boolean
  messageId?: number
  id?: number
  /** 系统通知 ID（发布推送时携带，用于已读与详情） */
  announceId?: number
}

type WsHandler = (msg: WsPushMessage) => void

/** 与后端 WebSocketCryptoSupport 约定的信封协议标识 */
const ENVELOPE_ENC = 'SM4-GCM'

let ws: WebSocket | null = null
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

function getWsUrl(ticket?: string): string {
  const proto = location.protocol === 'https:' ? 'wss' : 'ws'
  // 开发环境直连后端 8080：Vite 的 WS 代理会丢失查询参数；生产环境仍走同源 Nginx 代理。
  const base = import.meta.env.DEV
    ? `${proto}://${location.hostname}:8080/api/ws/message`
    : `${proto}://${location.host}/api/ws/message`
  const params: string[] = []
  const clientId = getClientId()
  if (clientId) params.push(`clientId=${encodeURIComponent(clientId)}`)
  if (ticket) params.push(`ticket=${encodeURIComponent(ticket)}`)
  return params.length ? `${base}?${params.join('&')}` : base
}

/** 申请 30 秒一次性 WS 握手票据（失败返回 undefined，同源场景可回退 HttpOnly Cookie） */
async function fetchWsTicket(): Promise<string | undefined> {
  try {
    const res = await request.post<{ ticket?: string }>('/auth/ws-ticket')
    return res?.data?.ticket || undefined
  } catch {
    return undefined
  }
}

/** 解析入站消息：加密连接下拒绝未加密明文帧（防降级）；信封解密失败返回 null（丢弃） */
function decodeIncoming(raw: string): string | null {
  if (!raw) return raw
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
    return sessionSm4Key ? null : raw
  }
  if (!sessionSm4Key) return null
  try {
    return decryptSm4(String(parsed.data || ''), sessionSm4Key)
  } catch {
    return null
  }
}

/** 组装出站消息：有会话密钥时加密为信封，加密失败返回 null 丢弃帧，绝不明文降级 */
function encodeOutgoing(payload: Record<string, unknown>): string | null {
  const json = JSON.stringify(payload)
  if (!sessionSm4Key) return json
  try {
    return JSON.stringify({ enc: ENVELOPE_ENC, data: encryptSm4(json, sessionSm4Key) })
  } catch {
    return null
  }
}

export function connectMessageWebSocket(): void {
  if (connecting || (ws && (ws.readyState === WebSocket.OPEN || ws.readyState === WebSocket.CONNECTING))) {
    return
  }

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
  if (encryptRequired && !currentKey) {
    // 强制加密模式下禁止无密钥降级建连
    return
  }
  keyWaitAttempts = 0
  connecting = true

  void fetchWsTicket().then((ticket) => {
    if (!connecting) return
    connecting = false

    // 建连瞬间再取一次当前有效密钥，确保与后端 Redis 保持一致
    const latestKey = getSecurityConfig().sm4Key || currentKey
    if (encryptRequired && !latestKey) {
      return
    }
    sessionSm4Key = latestKey
    ws = new WebSocket(getWsUrl(ticket))

    ws.onopen = () => {
      reconnectAttempts = 0
      startHeartbeat()
    }

    ws.onmessage = (ev: MessageEvent) => {
      const plain = decodeIncoming(ev.data as string)
      if (!plain) return
      try {
        const data = JSON.parse(plain) as WsPushMessage
        handlers.forEach((fn) => fn(data))
      } catch {
        /* 忽略格式异常消息 */
      }
    }

    ws.onclose = () => {
      stopHeartbeat()
      scheduleReconnect()
    }

    ws.onerror = () => {
      ws?.close()
    }
  })
}

export function disconnectMessageWebSocket(): void {
  connecting = false
  stopHeartbeat()
  if (reconnectTimer) {
    clearTimeout(reconnectTimer)
    reconnectTimer = null
  }
  reconnectAttempts = 99
  sessionSm4Key = null
  keyWaitAttempts = 0
  ws?.close()
  ws = null
}

export function onMessageWebSocket(handler: WsHandler): () => void {
  handlers.add(handler)
  return () => handlers.delete(handler)
}

/** 客户端通过 WS 发送（如正在输入） */
export function sendMessageWebSocket(payload: Record<string, unknown>): void {
  if (ws?.readyState === WebSocket.OPEN) {
    const encoded = encodeOutgoing(payload)
    if (encoded) {
      ws.send(encoded)
    }
  }
}

function startHeartbeat(): void {
  stopHeartbeat()
  heartbeatTimer = setInterval(() => {
    if (ws?.readyState === WebSocket.OPEN) {
      const encoded = encodeOutgoing({ type: 'ping' })
      if (encoded) {
        ws.send(encoded)
      }
    }
  }, 25000)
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
