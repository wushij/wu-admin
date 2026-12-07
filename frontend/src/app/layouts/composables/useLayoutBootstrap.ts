import { onMounted, onUnmounted } from 'vue'
import { useUserStore } from '@/shared/session/user.store'
import { useMessageStore } from '@/platform/messaging'
import { preloadDicts, COMMON_DICT_TYPES } from '@/platform/iam'
import { startMonitorBackground } from '@/platform/support'


export function useLayoutBootstrap(options: {
  initTheme: () => void
  loadSiteConfig: () => Promise<void>
  loadMessages: () => Promise<void>
}) {
  const userStore = useUserStore()
  const messageStore = useMessageStore()

  onMounted(async () => {
    options.initTheme()

    try {
      await userStore.getUserInfo()
    } catch (error) {
      console.error('获取用户信息失败', error)
    }
    options.loadMessages()
    messageStore.initWebSocket()
    options.loadSiteConfig()
    preloadDicts(COMMON_DICT_TYPES).catch(() => {})
    startMonitorBackground(userStore)
  })

  onUnmounted(() => {
    messageStore.destroyWebSocket()
  })
}
