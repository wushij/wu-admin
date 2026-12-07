import { ref, computed, onMounted, onActivated, onUnmounted, nextTick, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { openAlertDialog } from '@/shared/ui/feedback/useAlertDialog'
import type { InputInstance } from 'element-plus'
import {
  Search, Plus, MoreFilled, FullScreen, Setting, ChatDotRound, Bell, ArrowRight,
} from '@element-plus/icons-vue'
import {
  sendChat, getChatHistory, getChatUsers, readChat,
  clearChatHistory, blockUser, unblockUser,
  getChatGroups, sendGroupMessage, getGroupMessages,
  recallPrivateMessage, recallGroupMessage,
  canCreateChatGroup,
} from '../api'
import { CHAT_MSG_TYPE, CHAT_PAGE_SIZE } from '../constants/chat'
import {
  previewMessageText,
  canRecallMessage, isRecalledMessage,
} from '../utils/chat-message'
import {
  buildChatRenderItems, formatSearchPreview, renderTextContent, fileDisplayName,
  scrollBottom, groupAvatarStyle, formatTime, formatListTime,
  openChatFile, scrollToMessage as scrollToMessageEl,
} from './useChatRender'
import { useMention } from './useMention'
import { useChatTyping } from './useChatTyping'
import { useChatMedia } from './useChatMedia'
import { useChatSocket } from './useChatSocket'
import { useChatGroupManage } from './useChatGroupManage'
import { useUserStore } from '@/shared/session/user.store'
import { useMessageStore } from '@/platform/messaging/notice/stores/message'
import type { ChatUser, ChatGroup, ChatMessage, GroupMember } from '@/platform/messaging/types'
import { avatarFallback, buildUserAvatarMap, resolveChatAvatar } from '@/shared/utils/avatar'

/**
 * 聊天页组合根。
 *
 * <p>状态与私聊/群聊消息收发保留在此；「正在输入」「媒体上传」「WS 监听」
 * 「群资料与成员治理」分别下沉到独立 composable，本函数只负责组合与生命周期。</p>
 */
export function useChatPage() {
  const route = useRoute()
  const userStore = useUserStore()
  const messageStore = useMessageStore()
  const currentUserId = computed(() => userStore.userInfo?.userId)

  const chatMode = ref('private')
  const searchKeyword = ref('')
  const users = ref<ChatUser[]>([])
  const groups = ref<ChatGroup[]>([])
  const selectedUser = ref<ChatUser | null>(null)
  const selectedGroup = ref<ChatGroup | null>(null)
  const messages = ref<ChatMessage[]>([])
  const groupMessages = ref<ChatMessage[]>([])
  const inputContent = ref('')
  const groupInput = ref('')
  const loadingHistory = ref(false)
  const onlineMap = ref<Record<number, boolean>>({})
  const sidebarWidth = ref(parseInt(localStorage.getItem('chat-sidebar-width') || '260', 10))
  const isFullscreen = ref(false)

  const canCreateGroup = ref(false)
  const privatePageNo = ref(1)
  const privateTotal = ref(0)
  const groupPageNo = ref(1)
  const groupTotal = ref(0)
  const loadingMore = ref(false)
  const privateHasMore = computed(() => messages.value.length < privateTotal.value)
  const groupHasMore = computed(() => groupMessages.value.length < groupTotal.value)

  const groupInputRef = ref<InputInstance | null>(null)
  const groupMembers = ref<GroupMember[]>([])

  const userAvatarMap = computed(() => {
    const entries: Array<{ userId: number; avatar?: string | null }> = []
    if (currentUserId.value) {
      entries.push({ userId: currentUserId.value, avatar: userStore.userInfo.avatar })
    }
    users.value.forEach((u) => entries.push({ userId: u.id, avatar: u.avatar }))
    groupMembers.value.forEach((m) => entries.push({ userId: m.userId, avatar: m.avatar }))
    return buildUserAvatarMap(entries)
  })

  function contactAvatar(user?: Pick<ChatUser, 'id' | 'avatar' | 'nickname' | 'username'> | null) {
    if (!user) return undefined
    return resolveChatAvatar(user.id, userAvatarMap.value, user.avatar)
  }

  function messageAvatar(msg: ChatMessage) {
    return resolveChatAvatar(msg.senderId, userAvatarMap.value, msg.senderAvatar)
  }

  const typing = useChatTyping()

  const {
    mentionVisible, mentionKeyword, mentionIndex, pendingMentionIds,
    mentionCandidates, onGroupInput, pickMention,
    parseMentionIds, onGroupInputKeydown, resetMention,
  } = useMention(
    () => groupMembers.value,
    () => groupInput.value,
    (v) => { groupInput.value = v },
    () => currentUserId.value || 0,
  )

  const msgMenu = ref({
    visible: false,
    x: 0,
    y: 0,
    message: null as ChatMessage | null,
    scope: 'private' as 'private' | 'group',
    canRecall: false,
  })
  const messageSearchKeyword = ref('')
  const messageListRef = ref<HTMLElement | null>(null)
  const groupListRef = ref<HTMLElement | null>(null)

  const filteredUsers = computed(() => {
    const kw = searchKeyword.value.trim()
    if (!kw) return users.value
    return users.value.filter((u) =>
      (u.nickname || '').includes(kw) || (u.username || '').includes(kw),
    )
  })

  const filteredGroups = computed(() => {
    const kw = searchKeyword.value.trim()
    if (!kw) return groups.value
    return groups.value.filter((g) => (g.name || '').includes(kw))
  })

  const privateTabUnread = computed(() => {
    const fromList = users.value.reduce((sum, u) => sum + (Number(u.unreadCount) || 0), 0)
    return Math.max(fromList, messageStore.privateChatCount)
  })

  const groupTabUnread = computed(() => messageStore.groupChatUnread > 0)

  const searchMessageResults = computed(() => {
    const keyword = messageSearchKeyword.value.trim().toLowerCase()
    if (!keyword) return []
    const list = selectedGroup.value ? groupMessages.value : messages.value
    return list.filter((m) => {
      if (isRecalledMessage(m)) return false
      const text = previewMessageText(m).toLowerCase()
      return text.includes(keyword)
    })
  })

  const privateChatItems = computed(() => buildChatRenderItems(messages.value, currentUserId.value || 0))
  const groupChatItems = computed(() =>
    buildChatRenderItems(groupMessages.value, currentUserId.value || 0, true),
  )

  const userOptions = computed(() => users.value.filter((u) => u.id !== currentUserId.value))

  async function loadUsers() {
    const res = await getChatUsers()
    users.value = res.data ?? []
    users.value.forEach((u) => {
      onlineMap.value[u.id] = !!u.online
    })
  }

  async function loadGroups() {
    const res = await getChatGroups()
    groups.value = res.data ?? []
    messageStore.syncGroupNotifySettings(groups.value)
  }

  async function selectUser(user: ChatUser) {
    selectedGroup.value = null
    selectedUser.value = user
    messageStore.setActiveChatTarget({ type: 'user', id: user.id })
    messageSearchKeyword.value = ''
    messages.value = []
    privatePageNo.value = 1
    privateTotal.value = 0
    typing.clearTypingIndicator()
    await loadMessages()
    await readChat(user.id)
    user.unreadCount = 0
    await messageStore.refreshSummary()
  }

  async function loadMessages() {
    if (!selectedUser.value) return
    privatePageNo.value = 1
    loadingHistory.value = true
    try {
      const res = await getChatHistory(selectedUser.value.id, { pageNo: 1, pageSize: CHAT_PAGE_SIZE })
      messages.value = res.data?.list || []
      privateTotal.value = res.data?.total ?? messages.value.length
      await nextTick()
      scrollBottom(messageListRef)
    } finally {
      loadingHistory.value = false
    }
  }

  async function loadMorePrivate() {
    if (!selectedUser.value || loadingMore.value || !privateHasMore.value) return
    const el = messageListRef.value
    const prevHeight = el?.scrollHeight ?? 0
    const prevTop = el?.scrollTop ?? 0
    loadingMore.value = true
    try {
      const nextPage = privatePageNo.value + 1
      const res = await getChatHistory(selectedUser.value.id, { pageNo: nextPage, pageSize: CHAT_PAGE_SIZE })
      const older = res.data?.list || []
      if (!older.length) return
      privatePageNo.value = nextPage
      privateTotal.value = res.data?.total ?? privateTotal.value
      messages.value = [...older, ...messages.value]
      await nextTick()
      if (el) {
        el.scrollTop = el.scrollHeight - prevHeight + prevTop
      }
    } finally {
      loadingMore.value = false
    }
  }

  function onPrivateListScroll() {
    const el = messageListRef.value
    if (!el || loadingMore.value || !privateHasMore.value) return
    if (el.scrollTop <= 80) loadMorePrivate()
  }

  async function selectGroup(group: ChatGroup) {
    selectedUser.value = null
    selectedGroup.value = group
    messageStore.setActiveChatTarget({ type: 'group', id: group.id })
    messageStore.clearGroupUnread(group.id)
    messageSearchKeyword.value = ''
    groupMessages.value = []
    groupPageNo.value = 1
    groupTotal.value = 0
    resetMention()
    groupManage.groupNotifyMuted.value = !!group.notifyMuted
    await loadGroupMessages()
    await groupManage.refreshSelectedGroupContext()
    await groupManage.loadGroupMembersList()
  }

  async function loadGroupMessages() {
    if (!selectedGroup.value) return
    groupPageNo.value = 1
    loadingHistory.value = true
    try {
      const res = await getGroupMessages(selectedGroup.value.id, { pageNo: 1, pageSize: CHAT_PAGE_SIZE })
      groupMessages.value = res.data?.list || []
      groupTotal.value = res.data?.total ?? groupMessages.value.length
      await nextTick()
      scrollBottom(groupListRef)
    } finally {
      loadingHistory.value = false
    }
  }

  async function loadMoreGroup() {
    if (!selectedGroup.value || loadingMore.value || !groupHasMore.value) return
    const el = groupListRef.value
    const prevHeight = el?.scrollHeight ?? 0
    const prevTop = el?.scrollTop ?? 0
    loadingMore.value = true
    try {
      const nextPage = groupPageNo.value + 1
      const res = await getGroupMessages(selectedGroup.value.id, { pageNo: nextPage, pageSize: CHAT_PAGE_SIZE })
      const older = res.data?.list || []
      if (!older.length) return
      groupPageNo.value = nextPage
      groupTotal.value = res.data?.total ?? groupTotal.value
      groupMessages.value = [...older, ...groupMessages.value]
      await nextTick()
      if (el) {
        el.scrollTop = el.scrollHeight - prevHeight + prevTop
      }
    } finally {
      loadingMore.value = false
    }
  }

  function onGroupListScroll() {
    const el = groupListRef.value
    if (!el || loadingMore.value || !groupHasMore.value) return
    if (el.scrollTop <= 80) loadMoreGroup()
  }

  async function handleSend() {
    if (!inputContent.value.trim() || !selectedUser.value || selectedUser.value.isBlocked) return
    typing.cancelTypingSend()
    const res = await sendChat({
      receiverId: selectedUser.value.id,
      content: inputContent.value.trim(),
      msgType: CHAT_MSG_TYPE.TEXT,
    })
    const message = res.data
    if (!message) return
    messages.value.push(message)
    updateUserLastMsg(selectedUser.value.id, message.content, 1)
    inputContent.value = ''
    await nextTick()
    scrollBottom(messageListRef)
  }

  async function handleGroupSend() {
    if (!groupInput.value.trim() || !selectedGroup.value) return
    const mentionIds = parseMentionIds(groupInput.value)
    const res = await sendGroupMessage(selectedGroup.value.id, {
      content: groupInput.value.trim(),
      msgType: CHAT_MSG_TYPE.TEXT,
      mentionIds: mentionIds.length ? mentionIds : undefined,
    })
    const message = res.data
    if (!message) return
    groupMessages.value.push(message)
    groupInput.value = ''
    resetMention()
    await nextTick()
    scrollBottom(groupListRef)
  }

  async function handlePrivateAction(cmd: string) {
    if (!selectedUser.value) return
    const targetUser = selectedUser.value
    if (cmd === 'clear') {
      await openAlertDialog({
        title: '清空聊天记录',
        targetName: targetUser.nickname || targetUser.username,
        message: '清空后本地及服务端与该用户的历史聊天记录将永久清除，不可恢复。',
        severity: 'irreversible',
        confirmText: '清空记录',
        onConfirm: async () => {
          await clearChatHistory(targetUser.id)
          messages.value = []
          ElMessage.success('聊天记录已清空')
        },
      })
    } else if (cmd === 'block') {
      await blockUser(targetUser.id)
      targetUser.isBlocked = true
      ElMessage.success('已屏蔽该用户')
    } else if (cmd === 'unblock') {
      await unblockUser(targetUser.id)
      targetUser.isBlocked = false
      ElMessage.success('已解除屏蔽')
    }
  }

  function updateGroupLastMsg(
    groupId: number,
    senderName: string | undefined,
    content: string | undefined,
    msgType: number,
  ) {
    const g = groups.value.find((x) => x.id === groupId)
    if (g) {
      const display = previewMessageText({ content, msgType })
      g.lastMessage = `${senderName || ''}: ${display}`
    }
  }

  function updateUserLastMsg(userId: number, content: string | undefined, msgType: number) {
    const u = users.value.find((x) => x.id === userId)
    if (u) u.lastMessage = previewMessageText({ content, msgType })
  }

  function openMessageMenu(e: MouseEvent, message: ChatMessage, scope: 'private' | 'group') {
    if (isRecalledMessage(message)) return
    if (!canRecallMessage(message, currentUserId.value)) return
    msgMenu.value = {
      visible: true,
      x: e.clientX,
      y: e.clientY,
      message,
      scope,
      canRecall: true,
    }
  }

  function closeMessageMenu() {
    msgMenu.value.visible = false
  }

  async function handleRecallMessage() {
    const { message, scope } = msgMenu.value
    closeMessageMenu()
    if (!message?.id) return
    try {
      if (scope === 'private') {
        await recallPrivateMessage(message.id)
        messages.value = socket.applyRecallInList(messages.value, message.id)
      } else if (selectedGroup.value) {
        await recallGroupMessage(selectedGroup.value.id, message.id)
        groupMessages.value = socket.applyRecallInList(groupMessages.value, message.id)
      }
      ElMessage.success('已撤回')
    } catch (e: unknown) {
      const err = e as { message?: string }
      ElMessage.error(err?.message || '撤回失败')
    }
  }

  function onGroupEnterKeydown(e: Event | KeyboardEvent) {
    if (!(e instanceof KeyboardEvent)) return
    if (e.key === 'Enter' && !e.shiftKey) {
      if (mentionVisible.value && mentionCandidates.value.length) {
        e.preventDefault()
        pickMention(mentionCandidates.value[mentionIndex.value])
        return
      }
      e.preventDefault()
      handleGroupSend()
      return
    }
    onGroupInputKeydown(e)
  }

  function scrollToMessage(msgId: number) {
    const container = selectedGroup.value ? groupListRef.value : messageListRef.value
    scrollToMessageEl(msgId, container)
    messageSearchKeyword.value = ''
  }

  function startResize(e: MouseEvent) {
    const startX = e.clientX
    const startW = sidebarWidth.value
    const onMove = (ev: MouseEvent) => {
      sidebarWidth.value = Math.min(Math.max(startW + ev.clientX - startX, 200), 400)
    }
    const onUp = () => {
      localStorage.setItem('chat-sidebar-width', String(sidebarWidth.value))
      document.removeEventListener('mousemove', onMove)
      document.removeEventListener('mouseup', onUp)
      document.body.style.cursor = ''
      document.body.style.userSelect = ''
    }
    document.addEventListener('mousemove', onMove)
    document.addEventListener('mouseup', onUp)
    document.body.style.cursor = 'col-resize'
    document.body.style.userSelect = 'none'
  }

  const media = useChatMedia({
    selectedUser,
    selectedGroup,
    messages,
    groupMessages,
    messageListRef,
    groupListRef,
    updateUserLastMsg,
  })

  const groupManage = useChatGroupManage({
    currentUserId,
    userAvatarMap,
    users,
    groups,
    selectedGroup,
    groupMembers,
    chatMode,
    loadGroups,
    selectGroup,
    setGroupNotifyMutedLocal: (groupId, muted) => messageStore.setGroupNotifyMutedLocal(groupId, muted),
  })

  const socket = useChatSocket({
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
    clearTypingIndicator: typing.clearTypingIndicator,
    shouldIgnoreTyping: typing.shouldIgnoreTyping,
    showTyping: typing.showTyping,
    markPeerChatReceived: typing.markPeerChatReceived,
    refreshSummary: () => messageStore.refreshSummary(),
  })

  onMounted(async () => {
    document.addEventListener('click', closeMessageMenu)
    try {
      const res = await canCreateChatGroup()
      canCreateGroup.value = !!res.data
    } catch {
      canCreateGroup.value = userStore.userInfo?.roles?.includes('super_admin') ?? false
    }
    await loadUsers()
    await loadGroups()
    socket.setupWs()
    await applyRouteQuery()
  })

  onActivated(() => {
    loadUsers()
  })

  watch(
    () => messageStore.recallTick,
    () => {
      const data = messageStore.lastRecall
      if (data) socket.handleRecallWs(data)
    },
  )

  watch(
    () => messageStore.groupAnnouncementTick,
    () => {
      const data = messageStore.lastGroupAnnouncement
      if (data) groupManage.applyGroupAnnouncementPush(data)
    },
  )

  watch(
    () => [route.query.userId, route.query.groupId],
    () => {
      applyRouteQuery()
    },
  )

  async function applyRouteQuery() {
    const groupId = route.query.groupId
    if (groupId) {
      const g = groups.value.find((x) => String(x.id) === String(groupId))
      if (g) {
        chatMode.value = 'group'
        await selectGroup(g)
      }
      return
    }
    const userId = route.query.userId
    if (userId) {
      const u = users.value.find((x) => String(x.id) === String(userId))
      if (u) {
        chatMode.value = 'private'
        await selectUser(u)
      }
    }
  }

  onUnmounted(() => {
    document.removeEventListener('click', closeMessageMenu)
    typing.clearTypingIndicator()
    typing.cancelTypingSend()
    socket.cleanup()
    messageStore.setActiveChatTarget(null)
  })

  return {
    route, userStore, messageStore, currentUserId, userAvatarMap,
    contactAvatar, messageAvatar, chatMode, searchKeyword, users, groups,
    selectedUser, selectedGroup, messages, groupMessages, inputContent, groupInput,
    loadingHistory, onlineMap, sidebarWidth, isFullscreen, canCreateGroup,
    privateHasMore, groupHasMore, loadingMore, typingFromUserId: typing.typingFromUserId,
    mentionVisible, mentionKeyword, mentionIndex, groupInputRef, pendingMentionIds, mentionCandidates, pickMention, onGroupInput,
    msgMenu, messageSearchKeyword, messageListRef, groupListRef, previewVisible: media.previewVisible,
    previewUrl: media.previewUrl, showCreateGroup: groupManage.showCreateGroup,
    newGroupName: groupManage.newGroupName, newGroupMembers: groupManage.newGroupMembers,
    showGroupDetail: groupManage.showGroupDetail,
    groupMembers, groupLogs: groupManage.groupLogs, groupTab: groupManage.groupTab,
    membersLoading: groupManage.membersLoading, logsLoading: groupManage.logsLoading,
    editGroupName: groupManage.editGroupName, editGroupAnnouncement: groupManage.editGroupAnnouncement,
    addMemberIds: groupManage.addMemberIds, filteredUsers, filteredGroups,
    privateTabUnread, groupTabUnread, searchMessageResults, privateChatItems,
    groupChatItems, userOptions, isGroupOwner: groupManage.isGroupOwner,
    canEditGroup: groupManage.canEditGroup, availableAddUsers: groupManage.availableAddUsers,
    showGroupAnnouncementBar: groupManage.showGroupAnnouncementBar,
    showAnnouncementDetail: groupManage.showAnnouncementDetail,
    groupNotifyMuted: groupManage.groupNotifyMuted,
    announcementPublisherDisplay: groupManage.announcementPublisherDisplay,
    announcementPublisherAvatar: groupManage.announcementPublisherAvatar,
    announcementPublishTimeDisplay: groupManage.announcementPublishTimeDisplay,
    selectUser, selectGroup, loadMorePrivate, loadMoreGroup, onPrivateListScroll,
    onGroupListScroll, handleSend, handleGroupSend, handleUploadImage: media.handleUploadImage,
    handleUploadGroupImage: media.handleUploadGroupImage,
    handleUploadFile: media.handleUploadFile, handleUploadGroupFile: media.handleUploadGroupFile,
    handleCreateGroup: groupManage.handleCreateGroup,
    openGroupDetail: groupManage.openGroupDetail,
    handleQuit: groupManage.handleQuit, handleDissolve: groupManage.handleDissolve,
    handlePrivateAction, handleUpdateGroup: groupManage.handleUpdateGroup,
    handleAddMembers: groupManage.handleAddMembers,
    openAnnouncementDetail: groupManage.openAnnouncementDetail,
    dismissGroupAnnouncement: groupManage.dismissGroupAnnouncement,
    handleGroupNotifyMutedChange: groupManage.handleGroupNotifyMutedChange,
    canManageMember: groupManage.canManageMember,
    handleMemberAction: groupManage.handleMemberAction,
    handleGroupTabChange: groupManage.handleGroupTabChange, openChatFile,
    openMessageMenu, handleRecallMessage, onPrivateInput: () => typing.onPrivateInput(selectedUser.value),
    onGroupEnterKeydown,
    scrollToMessage, openImagePreview: media.openImagePreview, formatTime, formatListTime, startResize,
    CHAT_MSG_TYPE, Search, Plus, MoreFilled, FullScreen, Setting, ChatDotRound, Document, Bell, ArrowRight,
    formatSearchPreview, renderTextContent, fileDisplayName, groupAvatarStyle, avatarFallback, resolveChatAvatar,
  }
}
