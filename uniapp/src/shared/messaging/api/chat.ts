import { get, post, put, del } from '@/shared/http/client'
import { uploadFile } from '@/shared/http/upload'
import type { PageQuery, PageResult } from '@/shared/http/types'
import type { FileRecord } from '@/shared/contracts/file'
import type {
  ChatGroup,
  ChatGroupLogItem,
  ChatMessage,
  ChatUser,
  GroupMember,
} from '@/shared/messaging/types'

export interface CreateGroupPayload {
  name: string
  memberIds: number[]
}

export interface UpdateGroupPayload {
  id: number
  name?: string
  announcement?: string
}

export interface ChatSendPayload {
  receiverId?: number
  content: string
  msgType?: number
  mentionIds?: number[]
}

export function getChatUsers() {
  return get<ChatUser[]>('/system/chat/users')
}

export function createChatGroup(data: CreateGroupPayload) {
  return post<ChatGroup>('/system/chat/group/create', data)
}

export function updateChatGroup(data: UpdateGroupPayload) {
  return put<ChatGroup>('/system/chat/group/update', data)
}

export function addGroupMembers(groupId: number, userIds: number[]) {
  return post(`/system/chat/group/${groupId}/members`, { userIds })
}

/** 群列表；无企业 IM 权限的后台预热场景可传 silent403，避免弹出权限提示 */
export function getChatGroups(config?: { silent403?: boolean }) {
  return get<ChatGroup[]>('/system/chat/group/list', undefined, config)
}

export function getChatHistory(targetId: number, params?: PageQuery) {
  return get<PageResult<ChatMessage>>(`/system/chat/history/${targetId}`, params)
}

export function getGroupMessages(groupId: number, params?: PageQuery) {
  return get<PageResult<ChatMessage>>(`/system/chat/group/${groupId}/messages`, params)
}

export function readChat(senderId: number) {
  return post<boolean>(`/system/chat/read/${senderId}`)
}

export function sendChat(data: ChatSendPayload & { receiverId: number }) {
  return post<ChatMessage>('/system/chat/send', data)
}

export function sendGroupMessage(groupId: number, data: ChatSendPayload) {
  return post<ChatMessage>(`/system/chat/group/${groupId}/message`, data)
}

export function uploadChatImage(filePath: string) {
  return uploadFile<FileRecord>({ url: '/system/chat/upload/image', filePath })
}

export function uploadChatFile(filePath: string) {
  return uploadFile<FileRecord>({ url: '/system/chat/upload/file', filePath })
}

export function recallPrivateMessage(messageId: number) {
  return post<ChatMessage>(`/system/chat/recall/${messageId}`)
}

export function recallGroupMessage(groupId: number, messageId: number) {
  return post<ChatMessage>(`/system/chat/group/${groupId}/message/${messageId}/recall`)
}

export function sendTypingSignal(targetUserId: number) {
  return post(`/system/chat/typing/${targetUserId}`)
}

export function getGroupMembers(groupId: number) {
  return get<GroupMember[]>(`/system/chat/group/${groupId}/members`)
}

export function getGroupDetail(groupId: number) {
  return get<ChatGroup>(`/system/chat/group/${groupId}`)
}

export function markGroupAnnouncementRead(groupId: number) {
  return post<boolean>(`/system/chat/group/${groupId}/announcement/read`)
}

export function setGroupNotifyMuted(groupId: number, muted = true) {
  return post<boolean>(`/system/chat/group/${groupId}/notify-muted`, null, { params: { muted } })
}

export function getGroupLogs(groupId: number) {
  return get<ChatGroupLogItem[]>(`/system/chat/group/${groupId}/logs`)
}

export function removeGroupMember(groupId: number, memberUserId: number) {
  return del(`/system/chat/group/${groupId}/members/${memberUserId}`)
}

export function setGroupAdmin(groupId: number, memberUserId: number, admin = true) {
  return post(`/system/chat/group/${groupId}/admin/${memberUserId}`, null, { params: { admin } })
}

export function setGroupMuted(groupId: number, memberUserId: number, muted = true) {
  return post(`/system/chat/group/${groupId}/mute/${memberUserId}`, null, { params: { muted } })
}

export function transferGroupOwner(groupId: number, newOwnerId: number) {
  return post(`/system/chat/group/${groupId}/transfer/${newOwnerId}`)
}

export function quitGroup(groupId: number) {
  return post(`/system/chat/group/${groupId}/quit`)
}

export function dissolveGroup(groupId: number) {
  return del(`/system/chat/group/${groupId}`)
}

export function canCreateChatGroup() {
  return get<boolean>('/system/chat/can-create-group')
}
