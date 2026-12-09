<template>
  <MessageNotification />
  <H5BackButton />
  <AiWuAssistant />
  <AppSnackbar />
  <AppLightbox />
  <RiskChallengeHost />
</template>

<script setup lang="ts">
import { ROUTES } from '@/shared/contracts/routes'
import { onLaunch, onShow, onHide } from '@dcloudio/uni-app'
import { MessageNotification } from '@/platform/messaging'
import H5BackButton from '@/shared/nav/stack/H5BackButton.vue'
import { AiWuAssistant } from '@/platform/assistant'
import AppSnackbar from '@/shared/ui/feedback/AppSnackbar.vue'
import AppLightbox from '@/shared/ui/feedback/AppLightbox.vue'
import RiskChallengeHost from '@/app/components/RiskChallengeHost.vue'
import { useUserStore } from '@/shared/session/user.store'
import { useAppStore } from '@/shared/site/app.store'
import { setupRouteGuard, bootstrapSession } from '@/app/router/route-guard'
import { ensureH5Favicon } from '@/shared/site/h5-head/document-head'
import { hasToken } from '@/shared/security/token'
import { shouldRedirectAuthedUserToHome } from '@/shared/nav/stack/launch-route'
import { startSessionServices } from '@/app/bootstrap/session-services'
import { onMonitorAppHide, onMonitorAppShow } from '@/platform/support'
import { useMessageStore } from '@/platform/messaging'

onLaunch(async () => {
  setupRouteGuard()
  ensureH5Favicon()

  const appStore = useAppStore()
  try {
    await appStore.loadPublicConfig()
  } catch {
    /* 离线或后端未启动时使用默认文案 */
  }

  const userStore = useUserStore()
  if (hasToken()) {
    await bootstrapSession(() => userStore.ensureUserLoaded() as unknown as Promise<void>)
    if (hasToken()) {
      startSessionServices()
      if (shouldRedirectAuthedUserToHome()) {
        uni.switchTab({ url: ROUTES.TABS.HOME })
      }
    }
  }

  uni.onNetworkStatusChange((res) => {
    if (res.isConnected && hasToken()) {
      useMessageStore().reconnectWebSocket()
    }
  })
})

onShow(() => {
  if (hasToken()) {
    onMonitorAppShow()
    useMessageStore().reconnectWebSocket()
  }
})

onHide(() => {
  onMonitorAppHide()
})
</script>

<style lang="scss">
@use '@/shared/styles/reset.scss';
@use '@/shared/styles/iconfont.scss';
@use '@/shared/styles/module-themes.scss';
@use '@/shared/styles/common.scss';
@use '@/shared/styles/toast-h5.scss';
@use '@/shared/markdown/chat-markdown-global.scss';
@use '@/platform/assistant/index.scss';
</style>
