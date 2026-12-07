import { ref, computed, type ComputedRef, type Ref } from 'vue'
import { ElMessage } from 'element-plus'
import { openAlertDialog } from '@/shared/ui/feedback/useAlertDialog'
import {
  createChatGroup,
  getGroupDetail,
  getGroupLogs,
  getGroupMembers,
  updateChatGroup,
  quitGroup,
  dissolveGroup,
  addGroupMembers,
  removeGroupMember,
  setGroupAdmin,
  setGroupMuted,
  transferGroupOwner,
  markGroupAnnouncementRead,
  setGroupNotifyMuted,
} from '../api'
import { groupMemberDisplayName } from '../utils/chat-message'
import { formatTime } from './useChatRender'
import { resolveChatAvatar } from '@/shared/utils/avatar'
import type { WsPushMessage } from '@/shared/ws/client'
import type { ChatUser, ChatGroup, GroupMember, ChatGroupLogItem } from '@/platform/messaging/types'

export interface ChatGroupManageDeps {
  currentUserId: ComputedRef<number | undefined>
  userAvatarMap: ComputedRef<Map<number, string>>
  users: Ref<ChatUser[]>
  groups: Ref<ChatGroup[]>
  selectedGroup: Ref<ChatGroup | null>
  groupMembers: Ref<GroupMember[]>
  chatMode: Ref<string>
  loadGroups: () => Promise<void>
  selectGroup: (group: ChatGroup) => Promise<void>
  setGroupNotifyMutedLocal: (groupId: number, muted: boolean) => void
}

/**
 * 群组管理（建群、群详情、成员管理、群公告、退群/解散、免打扰）。
 *
 * <p>从 useChatPage 抽离；群消息收发仍留在主文件，本 composable 只负责群资料与成员治理。</p>
 */
export function useChatGroupManage(deps: ChatGroupManageDeps) {
  const {
    currentUserId,
    userAvatarMap,
    users,
    groups,
    selectedGroup,
    groupMembers,
    chatMode,
    loadGroups,
    selectGroup,
    setGroupNotifyMutedLocal,
  } = deps

  const showCreateGroup = ref(false)
  const newGroupName = ref('')
  const newGroupMembers = ref<number[]>([])
  const showGroupDetail = ref(false)
  const groupLogs = ref<ChatGroupLogItem[]>([])
  const groupTab = ref('info')
  const membersLoading = ref(false)
  const logsLoading = ref(false)
  const editGroupName = ref('')
  const editGroupAnnouncement = ref('')
  const addMemberIds = ref<number[]>([])
  const groupNotifyMuted = ref(false)
  const showAnnouncementDetail = ref(false)

  const isGroupOwner = computed(() => selectedGroup.value?.ownerId === currentUserId.value)

  const myGroupMember = computed(() => groupMembers.value.find((m) => m.userId === currentUserId.value))

  const canEditGroup = computed(() => {
    const role = myGroupMember.value?.role ?? selectedGroup.value?.myRole
    return role != null && role >= 1
  })

  const showGroupAnnouncementBar = computed(() => {
    const g = selectedGroup.value
    return !!g?.announcement?.trim() && !!g.announcementUnread
  })

  const announcementPublisherUserId = computed(() => {
    const g = selectedGroup.value
    return g?.announcementPublisherId ?? g?.ownerId
  })

  const announcementPublisherDisplay = computed(() => {
    const g = selectedGroup.value
    if (!g) return ''
    const resolveById = (userId?: number) => {
      if (!userId) return ''
      const member = groupMembers.value.find((m) => m.userId === userId)
      if (member) return groupMemberDisplayName(member)
      const user = users.value.find((u) => u.id === userId)
      if (user) return (user.nickname || user.username || '').trim()
      return ''
    }
    const fromId = resolveById(g.announcementPublisherId)
    if (fromId) return fromId
    if (g.announcementPublisherName?.trim()) return g.announcementPublisherName.trim()
    const fromOwner = resolveById(g.ownerId)
    if (fromOwner) return fromOwner
    return ''
  })

  const announcementPublisherAvatar = computed(() => {
    const g = selectedGroup.value
    const userId = announcementPublisherUserId.value
    if (!g || !userId) {
      return g?.announcementPublisherAvatar
        ? resolveChatAvatar(undefined, userAvatarMap.value, g.announcementPublisherAvatar)
        : undefined
    }
    const member = groupMembers.value.find((m) => m.userId === userId)
    const user = users.value.find((u) => u.id === userId)
    const raw = member?.avatar || user?.avatar || g.announcementPublisherAvatar
    return resolveChatAvatar(userId, userAvatarMap.value, raw)
  })

  const announcementPublishTimeDisplay = computed(() => {
    const g = selectedGroup.value
    const t = g?.announcementPublishTime || g?.updateTime
    return t ? formatTime(t) : ''
  })

  const availableAddUsers = computed(() => {
    const memberIds = groupMembers.value.map((m) => m.userId)
    return users.value.filter((u) => !memberIds.includes(u.id) && u.id !== currentUserId.value)
  })

  function mergeGroupContext(groupId: number, ctx: ChatGroup) {
    if (selectedGroup.value?.id === groupId) {
      Object.assign(selectedGroup.value, ctx)
      groupNotifyMuted.value = !!ctx.notifyMuted
    }
    const g = groups.value.find((x) => x.id === groupId)
    if (g) {
      g.name = ctx.name
      g.announcement = ctx.announcement
      g.updateTime = ctx.updateTime
      g.myRole = ctx.myRole
      g.notifyMuted = ctx.notifyMuted
      g.announcementUnread = ctx.announcementUnread
      g.announcementPublisherId = ctx.announcementPublisherId
      g.announcementPublisherName = ctx.announcementPublisherName
      g.announcementPublisherAvatar = ctx.announcementPublisherAvatar
      g.announcementPublishTime = ctx.announcementPublishTime
    }
  }

  async function refreshSelectedGroupContext() {
    if (!selectedGroup.value) return
    const res = await getGroupDetail(selectedGroup.value.id)
    if (res.data) mergeGroupContext(selectedGroup.value.id, res.data)
  }

  async function loadGroupMembersList() {
    if (!selectedGroup.value) return
    membersLoading.value = true
    try {
      const res = await getGroupMembers(selectedGroup.value.id)
      groupMembers.value = res.data ?? []
    } finally {
      membersLoading.value = false
    }
  }

  async function loadGroupLogs() {
    if (!selectedGroup.value) return
    logsLoading.value = true
    try {
      const res = await getGroupLogs(selectedGroup.value.id)
      groupLogs.value = res.data ?? []
    } finally {
      logsLoading.value = false
    }
  }

  function handleGroupTabChange(name: string | number) {
    if (name === 'logs') loadGroupLogs()
    if (name === 'members') loadGroupMembersList()
  }

  async function handleCreateGroup() {
    if (!newGroupName.value.trim() || !newGroupMembers.value.length) {
      ElMessage.warning('请输入群名称并选择成员')
      return
    }
    const res = await createChatGroup({ name: newGroupName.value.trim(), memberIds: newGroupMembers.value })
    if (!res.data) return
    ElMessage.success('群组创建成功')
    showCreateGroup.value = false
    newGroupName.value = ''
    newGroupMembers.value = []
    chatMode.value = 'group'
    await loadGroups()
    await selectGroup(res.data)
  }

  async function openGroupDetail() {
    addMemberIds.value = []
    groupTab.value = 'info'
    showGroupDetail.value = true
    await loadGroupMembersList()
    await refreshSelectedGroupContext()
    editGroupName.value = selectedGroup.value?.name || ''
    editGroupAnnouncement.value = selectedGroup.value?.announcement || ''
    groupNotifyMuted.value = !!selectedGroup.value?.notifyMuted
  }

  async function handleQuit() {
    const group = selectedGroup.value
    if (!group) return
    await openAlertDialog({
      title: '退出群组',
      targetName: group.name,
      message: '退出后将不再接收该群组的实时消息与通知，需由群成员重新邀请才可加入。',
      severity: 'warning',
      confirmText: '确认退出群组',
      onConfirm: async () => {
        await quitGroup(group.id)
        ElMessage.success('已退出群组')
        showGroupDetail.value = false
        selectedGroup.value = null
        await loadGroups()
      },
    })
  }

  async function handleDissolve() {
    const group = selectedGroup.value
    if (!group) return
    await openAlertDialog({
      title: '解散群组',
      targetName: group.name,
      message: '解散后该群组及所有群成员关系将被永久销毁且不可撤销。',
      severity: 'irreversible',
      confirmText: '永久解散群组',
      onConfirm: async () => {
        await dissolveGroup(group.id)
        ElMessage.success('群组已解散')
        showGroupDetail.value = false
        selectedGroup.value = null
        await loadGroups()
      },
    })
  }

  async function handleUpdateGroup() {
    if (!selectedGroup.value || !canEditGroup.value) return
    await updateChatGroup({
      id: selectedGroup.value.id,
      name: editGroupName.value,
      announcement: editGroupAnnouncement.value,
    })
    const res = await getGroupDetail(selectedGroup.value.id)
    if (res.data) {
      mergeGroupContext(selectedGroup.value.id, res.data)
      if (editGroupAnnouncement.value.trim()) {
        selectedGroup.value.announcementUnread = true
      }
    }
    editGroupName.value = selectedGroup.value.name || ''
    editGroupAnnouncement.value = selectedGroup.value.announcement || ''
    ElMessage.success('群组信息已更新')
    await loadGroups()
    if (groupTab.value === 'logs') await loadGroupLogs()
  }

  async function handleAddMembers() {
    const group = selectedGroup.value
    if (!group || !addMemberIds.value.length) return
    await addGroupMembers(group.id, addMemberIds.value)
    ElMessage.success('成员已添加')
    addMemberIds.value = []
    await loadGroupMembersList()
    await loadGroups()
    if (groupTab.value === 'logs') await loadGroupLogs()
  }

  function canManageMember(m: GroupMember) {
    if (m.userId === currentUserId.value) return false
    const me = myGroupMember.value
    if (!me) return false
    if (me.role === 2) return m.role !== 2
    if (me.role === 1) return m.role === 0
    return false
  }

  async function handleMemberAction(cmd: string, m: GroupMember) {
    if (!selectedGroup.value) return
    const gid = selectedGroup.value.id
    if (cmd === 'setAdmin') await setGroupAdmin(gid, m.userId, true)
    if (cmd === 'removeAdmin') await setGroupAdmin(gid, m.userId, false)
    if (cmd === 'mute') await setGroupMuted(gid, m.userId, true)
    if (cmd === 'unmute') await setGroupMuted(gid, m.userId, false)
    if (cmd === 'transfer') {
      const targetName = m.userNickname || m.nickname || '该成员'
      const ok = await openAlertDialog({
        title: '转让群主权限',
        targetName,
        message: `转让后你将失去群主最高管理权限，该操作不可直接撤回。`,
        severity: 'irreversible',
        confirmText: '确认转让群主',
        onConfirm: async () => {
          await transferGroupOwner(gid, m.userId)
          if (selectedGroup.value) selectedGroup.value.ownerId = m.userId
        },
      })
      if (!ok) return
    }
    if (cmd === 'remove') {
      const targetName = m.userNickname || m.nickname || '该成员'
      const ok = await openAlertDialog({
        title: '移出群成员',
        targetName,
        message: '移出后该成员将立即退出当前群组并失去查看群消息权限。',
        severity: 'danger',
        confirmText: '确认移出',
        onConfirm: async () => {
          await removeGroupMember(gid, m.userId)
        },
      })
      if (!ok) return
    }
    ElMessage.success('操作成功')
    await loadGroupMembersList()
    await loadGroups()
    if (groupTab.value === 'logs') await loadGroupLogs()
  }

  function sameGroupId(a?: number, b?: number | null) {
    return a != null && b != null && Number(a) === Number(b)
  }

  function applyGroupAnnouncementPush(data: WsPushMessage) {
    if (data.type !== 'groupAnnouncement' || data.groupId == null) return
    const groupId = Number(data.groupId)
    const patch: Partial<ChatGroup> = {
      announcementUnread: true,
      announcementPublisherId: data.senderId,
      announcementPublisherName: data.senderName,
    }
    if (data.announcement != null) patch.announcement = data.announcement
    const g = groups.value.find((x) => sameGroupId(x.id, groupId))
    if (g) Object.assign(g, patch)
    if (selectedGroup.value && sameGroupId(selectedGroup.value.id, groupId)) {
      Object.assign(selectedGroup.value, patch)
      void refreshSelectedGroupContext()
    }
  }

  async function openAnnouncementDetail() {
    await loadGroupMembersList()
    await refreshSelectedGroupContext()
    showAnnouncementDetail.value = true
  }

  async function dismissGroupAnnouncement() {
    if (!selectedGroup.value) return
    await markGroupAnnouncementRead(selectedGroup.value.id)
    selectedGroup.value.announcementUnread = false
    const g = groups.value.find((x) => x.id === selectedGroup.value!.id)
    if (g) g.announcementUnread = false
    showAnnouncementDetail.value = false
  }

  async function handleGroupNotifyMutedChange(val: string | number | boolean) {
    const muted = !!val
    if (!selectedGroup.value) return
    const prev = groupNotifyMuted.value
    groupNotifyMuted.value = muted
    try {
      await setGroupNotifyMuted(selectedGroup.value.id, muted)
      selectedGroup.value.notifyMuted = muted
      setGroupNotifyMutedLocal(selectedGroup.value.id, muted)
      const g = groups.value.find((x) => x.id === selectedGroup.value!.id)
      if (g) g.notifyMuted = muted
    } catch {
      groupNotifyMuted.value = prev
    }
  }

  return {
    showCreateGroup,
    newGroupName,
    newGroupMembers,
    showGroupDetail,
    groupLogs,
    groupTab,
    membersLoading,
    logsLoading,
    editGroupName,
    editGroupAnnouncement,
    addMemberIds,
    groupNotifyMuted,
    showAnnouncementDetail,
    isGroupOwner,
    myGroupMember,
    canEditGroup,
    showGroupAnnouncementBar,
    announcementPublisherDisplay,
    announcementPublisherAvatar,
    announcementPublishTimeDisplay,
    availableAddUsers,
    mergeGroupContext,
    refreshSelectedGroupContext,
    loadGroupMembersList,
    loadGroupLogs,
    handleGroupTabChange,
    handleCreateGroup,
    openGroupDetail,
    handleQuit,
    handleDissolve,
    handleUpdateGroup,
    handleAddMembers,
    canManageMember,
    handleMemberAction,
    applyGroupAnnouncementPush,
    openAnnouncementDetail,
    dismissGroupAnnouncement,
    handleGroupNotifyMutedChange,
  }
}
