import { computed, ref, type Ref } from 'vue'
import { CHAT_MSG_TYPE, CHAT_PAGE_SIZE } from '@/shared/messaging/chat-constants'
import {
  getChatHistory,
  getGroupMessages,
  recallPrivateMessage,
  recallGroupMessage,
} from '@/shared/messaging/api/chat'
import {
  canRecallMessage,
  markMessageRecalled,
} from '@/shared/messaging/chat-message'
import { showActionSheet } from '@/shared/ui/feedback/composables/dialog'
import type { WsPushMessage } from '@/shared/ws/client'
import type { ChatMessage } from '@/shared/messaging/types'

export interface UseChatMessagesDeps {
  targetType: Ref<'user' | 'group'>
  targetId: Ref<number>
  selfId: Ref<number | undefined>
}

/** 将 WebSocket 推送包转换为前端标准聊天消息实体 */
export function mapWsToMessage(data: WsPushMessage): ChatMessage {
  const time =
    typeof data.time === 'number'
      ? new Date(data.time).toISOString()
      : data.time || new Date().toISOString()
  return {
    id: Number(data.id || data.messageId || Date.now()),
    senderId: data.senderId,
    senderName: data.senderName,
    senderAvatar: data.senderAvatar,
    receiverId: data.receiverId,
    groupId: data.groupId,
    content: data.content,
    msgType: data.msgType ?? CHAT_MSG_TYPE.TEXT,
    sendTime: String(time),
  }
}

/** 聊天消息列表管理（历史分页、乐观消息占位更新、复制与撤回交互） */
export function useChatMessages(deps: UseChatMessagesDeps) {
  const messages = ref<ChatMessage[]>([])
  const loading = ref(false)
  const loadingMore = ref(false)
  const prependingHistory = ref(false)
  const pageNo = ref(1)
  const messageTotal = ref(0)

  const hasMoreHistory = computed(() => messages.value.length < messageTotal.value)

  /** 切换会话时重置消息与分页游标 */
  function resetHistoryState() {
    messages.value = []
    pageNo.value = 1
    messageTotal.value = 0
    loadingMore.value = false
    prependingHistory.value = false
  }

  function hasMessageId(id: number) {
    return messages.value.some((m) => Number(m.id) === id)
  }

  function replaceMessageById(messageId: number, next: ChatMessage) {
    const idx = messages.value.findIndex((m) => Number(m.id) === messageId)
    if (idx < 0) {
      if (!hasMessageId(Number(next.id))) messages.value.push(next)
      return
    }
    messages.value[idx] = next
  }

  function markMessageFailed(messageId: number) {
    const idx = messages.value.findIndex((m) => Number(m.id) === messageId)
    if (idx < 0) return
    messages.value[idx] = { ...messages.value[idx], sendStatus: 'failed' }
  }

  /** 将 WebSocket 推送回来的本人消息与本地乐观占位消息合并去重 */
  function absorbPendingSelfMessage(data: WsPushMessage): boolean {
    const uid = deps.selfId.value
    if (data.senderId !== uid) return false
    const id = Number(data.id || data.messageId || 0)
    if (id && hasMessageId(id)) return true
    const idx = messages.value.findIndex(
      (m) => m.id < 0 && m.sendStatus === 'pending' && m.senderId === uid,
    )
    if (idx < 0) return false
    messages.value[idx] = mapWsToMessage(data)
    return true
  }

  async function loadHistory() {
    loading.value = true
    pageNo.value = 1
    try {
      const res =
        deps.targetType.value === 'user'
          ? await getChatHistory(deps.targetId.value, { pageNo: 1, pageSize: CHAT_PAGE_SIZE })
          : await getGroupMessages(deps.targetId.value, { pageNo: 1, pageSize: CHAT_PAGE_SIZE })
      messages.value = res.data?.list || []
      messageTotal.value = res.data?.total ?? messages.value.length
    } finally {
      loading.value = false
    }
  }

  async function loadMoreHistory() {
    if (loading.value || loadingMore.value || !hasMoreHistory.value) return
    loadingMore.value = true
    prependingHistory.value = true
    try {
      const nextPage = pageNo.value + 1
      const res =
        deps.targetType.value === 'user'
          ? await getChatHistory(deps.targetId.value, { pageNo: nextPage, pageSize: CHAT_PAGE_SIZE })
          : await getGroupMessages(deps.targetId.value, { pageNo: nextPage, pageSize: CHAT_PAGE_SIZE })
      const older = res.data?.list || []
      if (!older.length) {
        messageTotal.value = messages.value.length
        return
      }
      pageNo.value = nextPage
      messageTotal.value = res.data?.total ?? messageTotal.value
      messages.value = [...older, ...messages.value]
    } finally {
      loadingMore.value = false
      prependingHistory.value = false
    }
  }

  function copyMessageText(msg: ChatMessage) {
    const type = msg.msgType ?? CHAT_MSG_TYPE.TEXT
    if (type !== CHAT_MSG_TYPE.TEXT || !msg.content?.trim()) return
    uni.setClipboardData({
      data: msg.content,
      success: () => uni.showToast({ title: '已复制', icon: 'success' }),
    })
  }

  async function recallMessage(msg: ChatMessage) {
    if (!canRecallMessage(msg, deps.selfId.value)) return
    try {
      if (deps.targetType.value === 'user') {
        await recallPrivateMessage(msg.id)
      } else {
        await recallGroupMessage(deps.targetId.value, msg.id)
      }
      messages.value = markMessageRecalled(messages.value, msg.id)
    } catch {
      uni.showToast({ title: '撤回失败', icon: 'none' })
    }
  }

  async function onMessageLongPress(msg: ChatMessage) {
    const actions: string[] = []
    const type = msg.msgType ?? CHAT_MSG_TYPE.TEXT
    if (type === CHAT_MSG_TYPE.TEXT && msg.content?.trim()) actions.push('复制')
    if (canRecallMessage(msg, deps.selfId.value)) actions.push('撤回')
    if (!actions.length) return
    try {
      const index = await showActionSheet({
        items: actions.map((label) => ({
          label,
          danger: label === '撤回',
        })),
      })
      const action = actions[index]
      if (action === '复制') copyMessageText(msg)
      else if (action === '撤回') await recallMessage(msg)
    } catch {
      /* 用户取消选择 */
    }
  }

  function isSelf(msg: ChatMessage) {
    return msg.senderId != null && msg.senderId === deps.selfId.value
  }

  return {
    messages,
    loading,
    loadingMore,
    prependingHistory,
    hasMoreHistory,
    resetHistoryState,
    hasMessageId,
    replaceMessageById,
    markMessageFailed,
    absorbPendingSelfMessage,
    loadHistory,
    loadMoreHistory,
    onMessageLongPress,
    isSelf,
  }
}
