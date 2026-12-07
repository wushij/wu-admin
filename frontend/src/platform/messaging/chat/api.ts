import { get, post, put, del } from '@/shared/http/request'
import type { AxiosRequestConfig } from 'axios'
import type { PageResult } from '@/shared/http/types'
import type { FileRecord } from '@/platform/support'
import type {
  ChatGroup,
  ChatGroupLogItem,
  ChatMessage,
  ChatUser,
  GroupMember,
  MessagePageQuery,
} from '../types'

/** 企业 IM 子域接口（后端 ChatController） */

export interface ChatSendPayload {
  receiverId?: number
  content: string
  msgType?: number
  mentionIds?: number[]
}

export interface CreateGroupPayload {
  name: string
  memberIds: number[]
}

export interface UpdateGroupPayload {
  id: number
  name?: string
  announcement?: string
}

export function sendChat(data: ChatSendPayload) {
  return post<ChatMessage>('/system/chat/send', data)
}

export function uploadChatImage(file: File) {
  const formData = new FormData()
  formData.append('file', file)
  return post<FileRecord>('/system/chat/upload/image', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
}

export function uploadChatFile(file: File) {
  const formData = new FormData()
  formData.append('file', file)
  return post<FileRecord>('/system/chat/upload/file', formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
}

export function canCreateChatGroup() {
  return get<boolean>('/system/chat/can-create-group')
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

export function getChatHistory(targetId: number, params?: MessagePageQuery) {
  return get<PageResult<ChatMessage>>(`/system/chat/history/${targetId}`, params)
}

export function getChatUsers() {
  return get<ChatUser[]>('/system/chat/users')
}

export function readChat(senderId: number) {
  return post(`/system/chat/read/${senderId}`)
}

export function getChatUnreadCount() {
  return get<number>('/system/chat/unread-count')
}

export function isUserOnline(userId: number) {
  return get<boolean>(`/system/chat/online/${userId}`)
}

export function clearChatHistory(targetId: number) {
  return del(`/system/chat/clear/${targetId}`)
}

export function blockUser(targetId: number) {
  return post(`/system/chat/block/${targetId}`)
}

export function unblockUser(targetId: number) {
  return del(`/system/chat/block/${targetId}`)
}

export function createChatGroup(data: CreateGroupPayload) {
  return post<ChatGroup>('/system/chat/group/create', data)
}

export function getChatGroups(config: AxiosRequestConfig = {}) {
  return get<ChatGroup[]>('/system/chat/group/list', undefined, config)
}

export function sendGroupMessage(groupId: number, data: ChatSendPayload) {
  return post<ChatMessage>(`/system/chat/group/${groupId}/message`, data)
}

export function getGroupMessages(groupId: number, params?: MessagePageQuery) {
  return get<PageResult<ChatMessage>>(`/system/chat/group/${groupId}/messages`, params)
}

export function getGroupMembers(groupId: number) {
  return get<GroupMember[]>(`/system/chat/group/${groupId}/members`)
}

export function getGroupLogs(groupId: number) {
  return get<ChatGroupLogItem[]>(`/system/chat/group/${groupId}/logs`)
}

export function getGroupDetail(groupId: number) {
  return get<ChatGroup>(`/system/chat/group/${groupId}`)
}

export function updateChatGroup(data: UpdateGroupPayload) {
  return put('/system/chat/group/update', data)
}

export function addGroupMembers(groupId: number, userIds: number[]) {
  return post(`/system/chat/group/${groupId}/members`, { userIds })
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

export function markGroupAnnouncementRead(groupId: number) {
  return post(`/system/chat/group/${groupId}/announcement/read`)
}

export function setGroupNotifyMuted(groupId: number, muted = true) {
  return post(`/system/chat/group/${groupId}/notify-muted`, null, { params: { muted } })
}

export function quitGroup(groupId: number) {
  return post(`/system/chat/group/${groupId}/quit`)
}

export function dissolveGroup(groupId: number) {
  return del(`/system/chat/group/${groupId}`)
}
