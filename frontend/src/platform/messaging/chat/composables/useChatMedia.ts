import { ref, nextTick, type Ref } from 'vue'
import { ElMessage } from 'element-plus'
import { openLightbox } from '@/shared/ui/feedback/useLightbox'
import { sendChat, sendGroupMessage, uploadChatImage, uploadChatFile } from '../api'
import { CHAT_MSG_TYPE } from '../constants/chat'
import { formatFilePayload, previewMessageText } from '../utils/chat-message'
import { scrollBottom } from './useChatRender'
import type { ChatUser, ChatGroup, ChatMessage } from '@/platform/messaging/types'

export interface ChatMediaDeps {
  selectedUser: Ref<ChatUser | null>
  selectedGroup: Ref<ChatGroup | null>
  messages: Ref<ChatMessage[]>
  groupMessages: Ref<ChatMessage[]>
  messageListRef: Ref<HTMLElement | null>
  groupListRef: Ref<HTMLElement | null>
  updateUserLastMsg: (userId: number, content: string | undefined, msgType: number) => void
}

/**
 * 聊天图片/文件上传与图片预览。
 *
 * <p>从 useChatPage 抽离，上传失败提示、消息回填与滚动逻辑保持原样。</p>
 */
export function useChatMedia(deps: ChatMediaDeps) {
  const {
    selectedUser,
    selectedGroup,
    messages,
    groupMessages,
    messageListRef,
    groupListRef,
    updateUserLastMsg,
  } = deps

  const previewVisible = ref(false)
  const previewUrl = ref('')

  async function handleUploadImage({ file }: { file: File }) {
    if (!selectedUser.value) return
    const res = await uploadChatImage(file)
    const url = res.data?.url
    if (!url) {
      ElMessage.error('图片上传失败')
      return
    }
    const msg = await sendChat({ receiverId: selectedUser.value.id, content: url, msgType: CHAT_MSG_TYPE.IMAGE })
    if (!msg.data) return
    messages.value.push(msg.data)
    updateUserLastMsg(selectedUser.value.id, '[图片]', 2)
    await nextTick()
    scrollBottom(messageListRef)
  }

  async function handleUploadGroupImage({ file }: { file: File }) {
    if (!selectedGroup.value) return
    const res = await uploadChatImage(file)
    const url = res.data?.url
    if (!url) {
      ElMessage.error('图片上传失败')
      return
    }
    const msg = await sendGroupMessage(selectedGroup.value.id, { content: url, msgType: CHAT_MSG_TYPE.IMAGE })
    if (msg.data) groupMessages.value.push(msg.data)
    await nextTick()
    scrollBottom(groupListRef)
  }

  async function handleUploadFile({ file }: { file: File }) {
    if (!selectedUser.value) return
    try {
      const res = await uploadChatFile(file)
      if (!res.data?.url) {
        ElMessage.error('文件上传失败')
        return
      }
      const payload = formatFilePayload({ ...res.data, url: res.data.url! })
      const msg = await sendChat({
        receiverId: selectedUser.value.id,
        content: payload,
        msgType: CHAT_MSG_TYPE.FILE,
      })
      if (!msg.data) return
      messages.value.push(msg.data)
      updateUserLastMsg(selectedUser.value.id, previewMessageText(msg.data), CHAT_MSG_TYPE.FILE)
      await nextTick()
      scrollBottom(messageListRef)
    } catch (e: unknown) {
      const err = e as { message?: string }
      ElMessage.error(err?.message || '文件上传失败')
    }
  }

  async function handleUploadGroupFile({ file }: { file: File }) {
    if (!selectedGroup.value) return
    try {
      const res = await uploadChatFile(file)
      if (!res.data?.url) {
        ElMessage.error('文件上传失败')
        return
      }
      const payload = formatFilePayload({ ...res.data, url: res.data.url! })
      const msg = await sendGroupMessage(selectedGroup.value.id, {
        content: payload,
        msgType: CHAT_MSG_TYPE.FILE,
      })
      if (msg.data) groupMessages.value.push(msg.data)
      await nextTick()
      scrollBottom(groupListRef)
    } catch (e: unknown) {
      const err = e as { message?: string }
      ElMessage.error(err?.message || '文件上传失败')
    }
  }

  function openImagePreview(url: string | undefined) {
    if (!url) return
    openLightbox({ src: url, title: '聊天图片预览' })
  }

  return {
    previewVisible,
    previewUrl,
    handleUploadImage,
    handleUploadGroupImage,
    handleUploadFile,
    handleUploadGroupFile,
    openImagePreview,
  }
}
