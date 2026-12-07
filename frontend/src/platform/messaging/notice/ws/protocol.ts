/**
 * 站内信 / 聊天实时推送协议类型。
 *
 * <p>连接建立、加密信封、心跳与重连等通用能力由 shared/ws/client 提供；
 * 本文件收口消息语义类型，供 notice/chat 子域引用。</p>
 */
export type { WsMessageType, WsPushMessage } from '@/shared/ws/client'
