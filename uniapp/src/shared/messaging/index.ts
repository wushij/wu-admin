/**
 * shared/messaging 公开出口。
 *
 * 消息与会话是主包（消息 Tab、全局通知、未读角标）与多个业务分包
 * 共同依赖的跨包能力，因此数据层、状态与导航逻辑统一收敛于此。
 */
export * from './types'
export { useMessageStore } from './store'
export { useMessageTab, MESSAGE_PREVIEW_LIMIT } from './useMessageTab'
export type { ChatSessionPreview, MessageTabKey } from './useMessageTab'
export { useNoticeWs } from './useNoticeWs'
export { openInboxItem, inboxBizLabel, inboxContentPreview } from './inbox-nav'
export { MESSAGE_CHANNELS } from './messageChannels'
export { previewMessageText } from './chat-message'
export * from './api/notice'
export * from './api/chat'
export * from './api/announce'
