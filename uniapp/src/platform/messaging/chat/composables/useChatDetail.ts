import { ref, computed, watch, onBeforeUnmount } from 'vue'
import { ROUTES } from '@/shared/contracts/routes'
import { useUserStore } from '@/shared/session/user.store'
import { useMessageStore } from '@/shared/messaging/store'
import {
  getChatUsers,
  getGroupDetail,
  getGroupMembers,
  markGroupAnnouncementRead,
  readChat,
  sendChat,
  sendGroupMessage,
  sendTypingSignal,
} from '@/shared/messaging/api/chat'
import {
  groupMemberDisplayName,
  markMessageRecalled,
  resolveRecallMessageId,
} from '@/shared/messaging/chat-message'
import { useMention } from '@/platform/messaging/chat/composables/useMention'
import { mapWsToMessage, useChatMessages } from '@/platform/messaging/chat/composables/useChatMessages'
import { useChatAttachments } from '@/platform/messaging/chat/composables/useChatAttachments'
import { onMessageWebSocket, type WsPushMessage } from '@/shared/ws/client'
import { buildUserAvatarMap, resolveChatAvatar } from '@/shared/http/file-url'
import type { ChatGroup, ChatMessage, ChatUser, GroupMember } from '@/shared/messaging/types'

const TYPING_HIDE_MS = 4000

/** 实时聊天详情主编排（会话上下文、WebSocket 推送、输入与 @ 提及、并组合消息列表与附件能力） */
export function useChatDetail() {
  const userStore = useUserStore()
  const messageStore = useMessageStore()

  const sending = ref(false)
  const input = ref('')
  const typingHint = ref('')
  const targetType = ref<'user' | 'group'>('user')
  const targetId = ref(0)
  const targetName = ref('')
  const peerOnline = ref(false)
  const groupInfo = ref<ChatGroup | null>(null)
  const groupMembers = ref<GroupMember[]>([])
  const peerUser = ref<Pick<ChatUser, 'id' | 'avatar' | 'nickname' | 'username'> | null>(null)
  const showAnnouncementModal = ref(false)
  const emojiVisible = ref(false)

  const selfId = computed(() => userStore.userInfo.userId)
  const chatMode = computed(() => (targetType.value === 'group' ? 'group' : 'private') as 'group' | 'private')

  const {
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
  } = useChatMessages({
    targetType,
    targetId,
    selfId,
  })

  function closeEmojiPanel() {
    emojiVisible.value = false
  }

  const { pickAttachment } = useChatAttachments({
    targetType,
    targetId,
    messages,
    sending,
    getSelfUserInfo: () => userStore.userInfo,
    hasMessageId,
    replaceMessageById,
    markMessageFailed,
    closeEmojiPanel,
  })

  const mention = useMention(
    () => groupMembers.value,
    () => input.value,
    (v) => {
      input.value = v
    },
    () => selfId.value ?? 0,
  )

  let offWs: (() => void) | null = null
  let typingTimer: ReturnType<typeof setTimeout> | null = null
  let typingSignalTimer: ReturnType<typeof setTimeout> | null = null

  const memberCount = computed(() => {
    const count = groupInfo.value?.memberCount
    if (count != null && count > 0) return count
    return groupMembers.value.length || 0
  })

  const avatarMap = computed(() => {
    const entries: Array<{ userId: number; avatar?: string | null }> = []
    const self = userStore.userInfo
    if (self.userId && self.avatar) entries.push({ userId: self.userId, avatar: self.avatar })
    if (peerUser.value?.id && peerUser.value.avatar) {
      entries.push({ userId: peerUser.value.id, avatar: peerUser.value.avatar })
    }
    groupMembers.value.forEach((m) => {
      if (m.userId && m.avatar) entries.push({ userId: m.userId, avatar: m.avatar })
    })
    return buildUserAvatarMap(entries)
  })

  function resolveMessageAvatar(msg: ChatMessage) {
    return resolveChatAvatar(msg.senderId, avatarMap.value, msg.senderAvatar)
  }

  function resolveMessageSenderName(msg: ChatMessage) {
    if (msg.senderId != null && msg.senderId === selfId.value) {
      return userStore.userInfo.nickname || userStore.userInfo.username || '我'
    }
    if (msg.senderName?.trim()) return msg.senderName.trim()
    if (targetType.value === 'group') {
      const member = groupMembers.value.find((m) => m.userId === msg.senderId)
      if (member) return groupMemberDisplayName(member)
    }
    if (peerUser.value && msg.senderId === peerUser.value.id) {
      return peerUser.value.nickname || peerUser.value.username || targetName.value || '对方'
    }
    return '成员'
  }

  const showAnnouncementBar = computed(() => {
    const g = groupInfo.value
    return !!g?.announcement?.trim() && !!g.announcementUnread
  })

  const announcementPublisher = computed(() => {
    const g = groupInfo.value
    if (!g) return ''
    if (g.announcementPublisherId) {
      const member = groupMembers.value.find((m) => m.userId === g.announcementPublisherId)
      if (member) return groupMemberDisplayName(member)
    }
    return g.announcementPublisherName?.trim() || ''
  })

  function updateNavTitle(name: string) {
    if (targetType.value === 'group') {
      uni.setNavigationBarTitle({ title: '\u200b' })
      return
    }
    if (targetType.value === 'user' && peerOnline.value) {
      uni.setNavigationBarTitle({ title: `${name} (在线)` })
      return
    }
    uni.setNavigationBarTitle({ title: name || '聊天' })
  }

  async function refreshGroupContext() {
    if (targetType.value !== 'group' || !targetId.value) return
    const res = await getGroupDetail(targetId.value)
    if (res.data) {
      groupInfo.value = { ...(groupInfo.value || { id: targetId.value, name: targetName.value }), ...res.data }
      if (res.data.name) targetName.value = res.data.name
      updateNavTitle(targetName.value)
    }
  }

  function applyGroupAnnouncementPush(data: WsPushMessage) {
    if (data.type !== 'groupAnnouncement' || data.groupId !== targetId.value) return
    const patch: Partial<ChatGroup> = {
      announcementUnread: true,
      announcementPublisherId: data.senderId,
      announcementPublisherName: data.senderName,
    }
    if (data.announcement != null) patch.announcement = data.announcement
    groupInfo.value = { ...(groupInfo.value || { id: targetId.value, name: targetName.value }), ...patch }
  }

  function clearTypingHint() {
    typingHint.value = ''
    if (typingTimer) {
      clearTimeout(typingTimer)
      typingTimer = null
    }
  }

  function handleWs(data: WsPushMessage) {
    if (data.recall) {
      const mid = resolveRecallMessageId(data)
      if (mid) messages.value = markMessageRecalled(messages.value, mid)
      return
    }

    if (data.type === 'groupAnnouncement') {
      applyGroupAnnouncementPush(data)
      return
    }

    if (data.type === 'presence' && targetType.value === 'user' && data.userId === targetId.value) {
      peerOnline.value = !!data.online
      updateNavTitle(targetName.value)
      return
    }

    if (data.type === 'typing' && targetType.value === 'user' && data.fromUserId === targetId.value) {
      if (data.active === false) {
        clearTypingHint()
        return
      }
      typingHint.value = '对方正在输入…'
      if (typingTimer) clearTimeout(typingTimer)
      typingTimer = setTimeout(clearTypingHint, TYPING_HIDE_MS)
      return
    }

    if (data.type === 'chat' && targetType.value === 'user') {
      const peerId = targetId.value
      const fromPeer = data.senderId === peerId
      const fromSelf = data.senderId === selfId.value
      if (!fromPeer && !fromSelf) return

      const id = Number(data.id || data.messageId || 0)
      if (id && hasMessageId(id)) return
      if (fromSelf && absorbPendingSelfMessage(data)) return

      if (fromPeer) clearTypingHint()
      messages.value.push(mapWsToMessage(data))
      if (fromPeer) {
        readChat(peerId).then(() => messageStore.refreshSummary())
      }
      return
    }

    if (data.type === 'groupChat' && targetType.value === 'group' && data.groupId === targetId.value) {
      const id = Number(data.id || data.messageId || 0)
      if (id && hasMessageId(id)) return
      if (data.senderId === selfId.value && absorbPendingSelfMessage(data)) return
      messages.value.push(mapWsToMessage(data))
    }
  }

  function bindWs() {
    offWs?.()
    offWs = onMessageWebSocket(handleWs)
  }

  async function init(type: 'user' | 'group', id: number, name: string, online = false) {
    targetType.value = type
    targetId.value = id
    targetName.value = name
    peerOnline.value = online
    resetHistoryState()
    groupMembers.value = []
    peerUser.value = null
    groupInfo.value = null
    showAnnouncementModal.value = false
    emojiVisible.value = false
    mention.resetMention()
    clearTypingHint()
    updateNavTitle(name)
    messageStore.setActiveChatTarget({ type, id })
    bindWs()
    if (type === 'user') {
      const userRes = await getChatUsers()
      const peer = (userRes.data || []).find((u) => u.id === id)
      peerUser.value = peer || { id, nickname: name, username: name }
      await readChat(id)
      messageStore.markPrivateChatRead(id)
      messageStore.refreshSummary()
    } else {
      messageStore.clearGroupUnread(id)
      const [memberRes, detailRes] = await Promise.all([
        getGroupMembers(id),
        getGroupDetail(id),
      ])
      groupMembers.value = memberRes.data || []
      groupInfo.value = detailRes.data || { id, name }
      if (groupInfo.value.name) targetName.value = groupInfo.value.name
      updateNavTitle(targetName.value)
    }
    await loadHistory()
  }

  function toggleEmoji() {
    const next = !emojiVisible.value
    emojiVisible.value = next
    if (next) uni.hideKeyboard()
  }

  function pickEmoji(emoji: string) {
    input.value += emoji
  }

  function openAnnouncement() {
    showAnnouncementModal.value = true
  }

  async function dismissAnnouncement() {
    if (!groupInfo.value) return
    await markGroupAnnouncementRead(groupInfo.value.id)
    groupInfo.value = { ...groupInfo.value, announcementUnread: false }
    showAnnouncementModal.value = false
  }

  function goGroupDetail() {
    if (!groupInfo.value?.id) return
    uni.navigateTo({ url: `${ROUTES.MESSAGING.CHAT_GROUP_DETAIL}?id=${groupInfo.value.id}` })
  }

  async function send() {
    const content = input.value.trim()
    if (!content) return
    sending.value = true
    try {
      const res =
        targetType.value === 'user'
          ? await sendChat({ receiverId: targetId.value, content })
          : await sendGroupMessage(targetId.value, {
              content,
              mentionIds: mention.parseMentionIds(content),
            })
      if (res.data) {
        const id = Number(res.data.id)
        if (!id || !hasMessageId(id)) messages.value.push(res.data)
      }
      input.value = ''
      mention.resetMention()
      clearTypingHint()
      // 发送后保持键盘；表情面板仅收起面板本身
      if (emojiVisible.value) closeEmojiPanel()
    } finally {
      sending.value = false
    }
  }

  watch(input, (val) => {
    if (targetType.value === 'group') {
      mention.onGroupInput()
      return
    }
    if (!targetId.value || !val.trim()) return
    if (typingSignalTimer) clearTimeout(typingSignalTimer)
    typingSignalTimer = setTimeout(() => {
      sendTypingSignal(targetId.value).catch(() => {})
    }, 400)
  })

  onBeforeUnmount(() => {
    offWs?.()
    offWs = null
    clearTypingHint()
    if (typingSignalTimer) clearTimeout(typingSignalTimer)
    messageStore.setActiveChatTarget(null)
    messageStore.refreshSummary()
  })

  return {
    messages,
    loading,
    loadingMore,
    prependingHistory,
    hasMoreHistory,
    sending,
    input,
    typingHint,
    targetType,
    targetId,
    targetName,
    groupInfo,
    memberCount,
    chatMode,
    selfId,
    resolveMessageAvatar,
    resolveMessageSenderName,
    showAnnouncementBar,
    showAnnouncementModal,
    announcementPublisher,
    emojiVisible,
    init,
    loadMoreHistory,
    refreshGroupContext,
    send,
    pickAttachment,
    closeEmojiPanel,
    toggleEmoji,
    pickEmoji,
    openAnnouncement,
    dismissAnnouncement,
    goGroupDetail,
    onMessageLongPress,
    isSelf,
    mentionVisible: mention.mentionVisible,
    mentionCandidates: mention.mentionCandidates,
    pickMention: mention.pickMention,
  }
}
