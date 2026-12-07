import { ref } from 'vue'
import { sendTypingSignal } from '../api'

/**
 * 私聊「正在输入」提示与发送节流。
 *
 * <p>从 useChatPage 抽离，避免输入状态与聊天主流程混在同一文件。</p>
 */
export function useChatTyping() {
  const typingFromUserId = ref<number | null>(null)
  let typingHideTimer: ReturnType<typeof setTimeout> | null = null
  let typingSendTimer: ReturnType<typeof setTimeout> | null = null
  /** 收到对方消息后短时间内忽略迟到的 typing 包，避免「已发消息仍显示输入中」 */
  let lastChatFromPeerAt = 0
  const TYPING_HIDE_MS = 2000
  const TYPING_IGNORE_AFTER_CHAT_MS = 1200

  function clearTypingIndicator() {
    typingFromUserId.value = null
    if (typingHideTimer) {
      clearTimeout(typingHideTimer)
      typingHideTimer = null
    }
  }

  function cancelTypingSend() {
    if (typingSendTimer) {
      clearTimeout(typingSendTimer)
      typingSendTimer = null
    }
  }

  /** 收到对方聊天消息时调用，用于抑制迟到的 typing 包 */
  function markPeerChatReceived() {
    lastChatFromPeerAt = Date.now()
  }

  function shouldIgnoreTyping() {
    return Date.now() - lastChatFromPeerAt < TYPING_IGNORE_AFTER_CHAT_MS
  }

  function showTyping(userId: number) {
    typingFromUserId.value = userId
    if (typingHideTimer) clearTimeout(typingHideTimer)
    typingHideTimer = setTimeout(clearTypingIndicator, TYPING_HIDE_MS)
  }

  /** 私聊输入时按 300ms 节流上报 typing 信号 */
  function onPrivateInput(target: { id: number; isBlocked?: boolean } | null) {
    if (!target || target.isBlocked) return
    cancelTypingSend()
    typingSendTimer = setTimeout(() => {
      typingSendTimer = null
      sendTypingSignal(target.id).catch(() => {})
    }, 300)
  }

  return {
    typingFromUserId,
    clearTypingIndicator,
    cancelTypingSend,
    markPeerChatReceived,
    shouldIgnoreTyping,
    showTyping,
    onPrivateInput,
  }
}
