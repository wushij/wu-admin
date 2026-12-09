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
      // 登录成功或路由守卫已拉取过用户信息与菜单时直接复用，避免重复 /auth/info
      await userStore.ensureUserLoaded()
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
