<template>
  <PageTabShell>
    <MineHero
      :nickname="nickname"
      :avatar="avatar"
      :roles="roles"
      :dept-name="deptName"
      :post-names="postNames"
      :last-login-time="profile?.lastLoginTime"
      :last-login-ip="profile?.lastLoginIp"
      :status="profile?.status"
      @click="go(ROUTES.IAM.PROFILE)"
    />

    <MenuSection
      v-for="group in menuGroups"
      :key="group.key"
      :title="group.title"
    >
      <MenuCell
        v-for="item in group.items"
        :key="item.key"
        :icon="item.icon"
        :label="item.label"
        :desc="item.desc"
        :theme="item.theme"
        :badge="item.badge"
        @click="go(item.path)"
      />
    </MenuSection>

    <button class="logout-btn" @click="onLogout">
      <text>退出登录</text>
    </button>

    <AppDialogHost />
  </PageTabShell>
</template>

<script setup lang="ts">
import { ROUTES } from '@/shared/contracts/routes'
import { computed, onMounted } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import PageTabShell from '@/app/layouts/PageTabShell.vue'
import MineHero from './components/MineHero.vue'
import MenuSection from './components/MenuSection.vue'
import MenuCell from './components/MenuCell.vue'
import AppDialogHost from '@/shared/ui/feedback/AppDialogHost.vue'
import { useUserStore } from '@/shared/session/user.store'
import { useMessageStore } from '@/platform/messaging'
import { useTabBarPage } from '@/app/layouts/tab-bar/useTabBarPage'
import { useMinePage } from './composables/useMinePage'
import { useMineMenu } from '@/app/tabs/mine/composables/useMineMenu'
import { showConfirm } from '@/shared/ui/feedback/composables/dialog'

useTabBarPage(3)

const userStore = useUserStore()
const messageStore = useMessageStore()
const { profile, nickname, avatar, roles } = useMinePage()
const { menuGroups } = useMineMenu()

const deptName = computed(() => profile.value?.deptName || '')
const postNames = computed(() => profile.value?.postNames?.join('、') || '')

const TAB_PAGES = new Set<string>([
  ROUTES.TABS.HOME,
  ROUTES.TABS.WORK,
  ROUTES.TABS.MESSAGE,
  ROUTES.TABS.MINE,
])

function go(url: string) {
  if (TAB_PAGES.has(url)) {
    uni.switchTab({ url })
    return
  }
  uni.navigateTo({ url })
}

async function onLogout() {
  const { confirmed } = await showConfirm({
    title: '退出登录',
    content: '确定要退出当前账号吗？',
    confirmText: '退出',
    cancelText: '取消',
    tone: 'danger',
  })
  if (!confirmed) return
  await userStore.logoutAction()
}

onMounted(() => {
  messageStore.refreshSummary()
})

onShow(() => {
  messageStore.refreshSummary()
})
</script>

<style lang="scss" scoped>

.logout-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: 88rpx;
  margin-top: 8rpx;
  background: transparent;
  color: $color-danger;
  font-size: $font-size-base;
  font-weight: $font-weight-semibold;
  border: none;
}

.logout-btn::after {
  border: none;
}
</style>
