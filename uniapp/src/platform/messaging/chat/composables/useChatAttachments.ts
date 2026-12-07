import type { Ref } from 'vue'
import { CHAT_MSG_TYPE } from '@/shared/messaging/chat-constants'
import {
  sendChat,
  sendGroupMessage,
  uploadChatImage,
  uploadChatFile,
} from '@/shared/messaging/api/chat'
import {
  formatFilePayload,
  isImageFileMeta,
} from '@/shared/messaging/chat-message'
import { showActionSheet } from '@/shared/ui/feedback/composables/dialog'
import { isUserCancelError } from '@/shared/utils/uni-error'
import { compressChatImage } from '@/shared/utils/image-compress'
import type { ChatMessage } from '@/shared/messaging/types'

let tempMessageSeq = 0

function nextTempMessageId() {
  tempMessageSeq += 1
  return -(Date.now() + tempMessageSeq)
}

export interface SelfSenderProfile {
  userId?: number
  nickname?: string
  username?: string
  avatar?: string
}

export interface UseChatAttachmentsDeps {
  targetType: Ref<'user' | 'group'>
  targetId: Ref<number>
  messages: Ref<ChatMessage[]>
  sending: Ref<boolean>
  getSelfUserInfo: () => SelfSenderProfile
  hasMessageId: (id: number) => boolean
  replaceMessageById: (messageId: number, next: ChatMessage) => void
  markMessageFailed: (messageId: number) => void
  closeEmojiPanel: () => void
}

/** 聊天图片/文件选择、压缩上传与乐观消息发送交互 */
export function useChatAttachments(deps: UseChatAttachmentsDeps) {
  function buildOptimisticImageMessage(localPreview: string): ChatMessage {
    const self = deps.getSelfUserInfo()
    return {
      id: nextTempMessageId(),
      senderId: self.userId,
      senderName: self.nickname || self.username || '我',
      senderAvatar: self.avatar,
      content: localPreview,
      msgType: CHAT_MSG_TYPE.IMAGE,
      localPreview,
      sendStatus: 'pending',
      sendTime: new Date().toISOString(),
    }
  }

  /** 先本地占位展示预览图，再后台压缩上传并替换为服务端消息 */
  async function sendChatImageOptimistic(rawPath: string) {
    const optimistic = buildOptimisticImageMessage(rawPath)
    const tempId = optimistic.id
    deps.messages.value.push(optimistic)

    try {
      const filePath = await compressChatImage(rawPath)
      const uploadRes = await uploadChatImage(filePath)
      const url = uploadRes.data?.url
      if (!url) throw new Error('图片上传失败')

      const res =
        deps.targetType.value === 'user'
          ? await sendChat({ receiverId: deps.targetId.value, content: url, msgType: CHAT_MSG_TYPE.IMAGE })
          : await sendGroupMessage(deps.targetId.value, { content: url, msgType: CHAT_MSG_TYPE.IMAGE })

      if (!res.data) throw new Error('消息发送失败')
      const serverMsg: ChatMessage = {
        ...res.data,
        msgType: res.data.msgType ?? CHAT_MSG_TYPE.IMAGE,
        content: res.data.content ?? url,
      }
      deps.replaceMessageById(tempId, serverMsg)
    } catch {
      deps.markMessageFailed(tempId)
      uni.showToast({ title: '图片发送失败', icon: 'none' })
    }
  }

  async function sendMediaMessage(content: string, msgType: number) {
    const res =
      deps.targetType.value === 'user'
        ? await sendChat({ receiverId: deps.targetId.value, content, msgType })
        : await sendGroupMessage(deps.targetId.value, { content, msgType })
    if (res.data) {
      const id = Number(res.data.id)
      const msg: ChatMessage = {
        ...res.data,
        msgType: res.data.msgType ?? msgType,
        content: res.data.content ?? content,
      }
      if (!id || !deps.hasMessageId(id)) deps.messages.value.push(msg)
    }
  }

  async function pickImage() {
    let filePath: string | undefined
    try {
      const choose = await uni.chooseImage({ count: 1, sizeType: ['compressed'] })
      filePath = choose.tempFilePaths?.[0]
    } catch (err) {
      if (isUserCancelError(err)) return
      uni.showToast({ title: '图片发送失败', icon: 'none' })
      return
    }
    if (!filePath) return
    deps.closeEmojiPanel()
    await sendChatImageOptimistic(filePath)
  }

  async function pickFile() {
    let filePath: string | undefined
    let fileName: string | undefined
    let fileMime: string | undefined
    try {
      const picked = await new Promise<{
        path?: string
        name?: string
        mime?: string
      }>((resolve, reject) => {
        uni.chooseFile({
          count: 1,
          success: (res) => {
            const file = (res.tempFiles as { path?: string; name?: string; type?: string }[])?.[0]
            resolve({
              path: res.tempFilePaths?.[0] || file?.path,
              name: file?.name,
              mime: file?.type,
            })
          },
          fail: reject,
        })
      })
      filePath = picked.path
      fileName = picked.name || filePath?.split(/[/\\]/).pop()
      fileMime = picked.mime
    } catch (err) {
      if (isUserCancelError(err)) return
      uni.showToast({ title: '文件发送失败', icon: 'none' })
      return
    }
    if (!filePath) return

    const asImage = isImageFileMeta(fileName, fileMime)
    if (asImage) {
      deps.closeEmojiPanel()
      await sendChatImageOptimistic(filePath)
      return
    }

    deps.sending.value = true
    try {
      const uploadRes = await uploadChatFile(filePath)
      if (!uploadRes.data?.url) {
        uni.showToast({ title: '文件上传失败', icon: 'none' })
        return
      }
      const payload = formatFilePayload({ ...uploadRes.data, url: uploadRes.data.url })
      await sendMediaMessage(payload, CHAT_MSG_TYPE.FILE)
    } catch {
      uni.showToast({ title: '文件发送失败', icon: 'none' })
    } finally {
      deps.sending.value = false
    }
  }

  /** 弹出底部菜单选择发送图片或文件 */
  async function pickAttachment() {
    deps.closeEmojiPanel()
    try {
      const index = await showActionSheet({
        items: [{ label: '图片' }, { label: '文件' }],
      })
      if (index === 0) await pickImage()
      else await pickFile()
    } catch {
      /* 用户取消选择 */
    }
  }

  return {
    pickAttachment,
  }
}
