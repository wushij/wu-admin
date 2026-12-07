import { reactive } from 'vue'

export type SnackbarTone = 'default' | 'success' | 'warning' | 'danger'

export interface SnackbarOptions {
  message: string
  tone?: SnackbarTone
  actionText?: string
  duration?: number
  bottomOffset?: number
  onAction?: () => void | Promise<void>
}

interface SnackbarState {
  visible: boolean
  message: string
  tone: SnackbarTone
  actionText: string
  bottomOffset: number | null
  busy: boolean
}

export const snackbarState = reactive<SnackbarState>({
  visible: false,
  message: '',
  tone: 'default',
  actionText: '',
  bottomOffset: null,
  busy: false,
})

let hideTimer: ReturnType<typeof setTimeout> | null = null
let activeAction: (() => void | Promise<void>) | undefined

function clearTimer() {
  if (hideTimer) {
    clearTimeout(hideTimer)
    hideTimer = null
  }
}

export function hideSnackbar() {
  clearTimer()
  snackbarState.visible = false
  snackbarState.busy = false
  activeAction = undefined
}

export function showSnackbar(options: SnackbarOptions) {
  clearTimer()
  snackbarState.message = options.message
  snackbarState.tone = options.tone ?? 'default'
  snackbarState.actionText = options.actionText ?? ''
  snackbarState.bottomOffset = options.bottomOffset ?? null
  snackbarState.busy = false
  activeAction = options.onAction
  snackbarState.visible = true

  const duration = options.duration ?? (options.actionText ? 4000 : 2800)
  if (duration > 0) {
    hideTimer = setTimeout(() => {
      hideSnackbar()
    }, duration)
  }
}

/** 触发操作按钮时先清除定时器，杜绝自动关闭与撤销/重试的竞态 */
export async function triggerSnackbarAction() {
  if (snackbarState.busy) return
  clearTimer()
  const fn = activeAction
  if (!fn) {
    hideSnackbar()
    return
  }
  snackbarState.busy = true
  try {
    await fn()
  } finally {
    hideSnackbar()
  }
}
