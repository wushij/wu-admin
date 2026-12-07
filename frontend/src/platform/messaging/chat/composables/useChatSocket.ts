import { nextTick, type ComputedRef, type Ref } from 'vue'
import { readChat } from '../api'
import { CHAT_MSG_TYPE } from '../constants/chat'
import { markMessageRecalled, resolveRecallMessageId } from '../utils/chat-message'
import { scrollBottom } from './useChatRender'
import { onMessageWebSocket, type WsPushMessage } from '@/shared/ws/client'
import type { ChatUser, ChatGroup, ChatMessage } from '@/platform/messaging/types'

export interface ChatSocketDeps {
  currentUserId: ComputedRef<number | undefined>
  users: Ref<ChatUser[]>
  groups: Ref<ChatGroup[]>
  selectedUser: Ref<ChatUser | null>
  selectedGroup: Ref<ChatGroup | null>
  messages: Ref<ChatMessage[]>
  groupMessages: Ref<ChatMessage[]>
  onlineMap: Ref<Record<number, boolean>>
  messageListRef: Ref<HTMLElement | null>
  groupListRef: Ref<HTMLElement | null>
  updateUserLastMsg: (userId: number, content: string | undefined, msgType: number) => void
  updateGroupLastMsg: (
    groupId: number,
    senderName: string | undefined,
    content: string | undefined,
    msgType: number,
  ) => void
  clearTypingIndicator: () => void
  shouldIgnoreTyping: () => boolean
  showTyping: (userId: number) => void
  markPeerChatReceived: () => void
  refreshSummary: () => Promise<unknown>
}

/**
 * 聊天实时消息监听（在线状态 / typing / 私聊与群聊推送 / 撤回）。
 *
 * <p>从 useChatPage 抽离；撤回仍由 messageStore 的 recallTick 驱动，
 * 这里只处理推送消息对当前会话与联系人列表的增量更新。</p>
 */
export function useChatSocket(deps: ChatSocketDeps) {
  const {
    currentUserId,
    users,
    groups,
    selectedUser,
    selectedGroup,
    messages,
    groupMessages,
    onlineMap,
    messageListRef,
    groupListRef,
    updateUserLastMsg,
    updateGroupLastMsg,
    clearTypingIndicator,
    shouldIgnoreTyping,
    showTyping,
    markPeerChatReceived,
    refreshSummary,
  } = deps

  let offWs: (() => void) | null = null

  function applyRecallInList(list: ChatMessage[], messageId?: number | string) {
    return markMessageRecalled(list, messageId ?? 0)
  }

  function handleRecallWs(data: WsPushMessage) {
    const messageId = resolveRecallMessageId(data)
    if (!messageId) return

    if (data.groupId != null) {
      if (selectedGroup.value?.id === data.groupId) {
        groupMessages.value = applyRecallInList(groupMessages.value, messageId)
      }
      const g = groups.value.find((x) => x.id === data.groupId)
      if (g) {
        const who = data.senderId === currentUserId.value ? '你' : data.senderName || ''
        g.lastMessage = who ? `${who}: [撤回了一条消息]` : '[撤回了一条消息]'
      }
      return
    }

    const inCurrentPrivateChat =
      selectedUser.value &&
      (data.senderId === selectedUser.value.id || data.senderId === currentUserId.value)
    if (inCurrentPrivateChat) {
      messages.value = applyRecallInList(messages.value, messageId)
    }
    if (data.senderId != null) {
      const u = users.value.find((x) => x.id === data.senderId)
      if (u) u.lastMessage = '[撤回了一条消息]'
    }
  }

  function setupWs() {
    offWs = onMessageWebSocket((data) => {
      // 撤回由 messageStore + recallTick watch 统一处理，此处不可再 push 消息
      if (data.recall) return

      if (data.type === 'presence' && data.userId != null) {
        onlineMap.value[data.userId] = !!data.online
        const u = users.value.find((x) => x.id === data.userId)
        if (u) u.online = !!data.online
        return
      }

      if (data.type === 'typing' && data.fromUserId != null) {
        if (selectedUser.value?.id === data.fromUserId) {
          if (data.active === false) {
            clearTypingIndicator()
            return
          }
          if (shouldIgnoreTyping()) return
          showTyping(data.fromUserId)
        }
        return
      }
      if (data.type === 'chat' && data.senderId != null) {
        const senderId = data.senderId
        updateUserLastMsg(senderId, data.content, data.msgType || CHAT_MSG_TYPE.TEXT)
        const u = users.value.find((x) => x.id === senderId)
        if (u && selectedUser.value?.id !== senderId) {
          u.unreadCount = (u.unreadCount || 0) + 1
        }
        if (selectedUser.value?.id === senderId) {
          markPeerChatReceived()
          clearTypingIndicator()
          messages.value.push({
            id: data.id || data.messageId || Date.now(),
            senderId,
            senderName: data.senderName,
            senderAvatar: data.senderAvatar,
            content: data.content,
            msgType: data.msgType || CHAT_MSG_TYPE.TEXT,
            sendTime: new Date().toISOString(),
          })
          nextTick(() => scrollBottom(messageListRef))
          readChat(senderId).then(() => refreshSummary())
        }
      }
      if (data.type === 'groupAnnouncement') {
        return
      }
      if (data.type === 'groupChat' && data.groupId != null) {
        const groupId = data.groupId
        updateGroupLastMsg(groupId, data.senderName, data.content, data.msgType || CHAT_MSG_TYPE.TEXT)
        if (selectedGroup.value?.id === groupId) {
          groupMessages.value.push({
            id: data.id || data.messageId || Date.now(),
            groupId,
            senderId: data.senderId,
            senderName: data.senderName,
            senderAvatar: data.senderAvatar,
            content: data.content,
            msgType: data.msgType || CHAT_MSG_TYPE.TEXT,
            sendTime: new Date().toISOString(),
          })
          nextTick(() => scrollBottom(groupListRef))
        }
      }
    })
  }

  function cleanup() {
    offWs?.()
    offWs = null
  }

  return { setupWs, handleRecallWs, applyRecallInList, cleanup }
}
