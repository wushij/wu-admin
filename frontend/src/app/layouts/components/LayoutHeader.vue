<template>
  <header class="header">
    <div class="header-left">
      <button
        type="button"
        class="collapse-btn"
        :aria-label="isCollapse ? '展开侧边栏' : '收起侧边栏'"
        @click="$emit('toggleCollapse')"
      >
        <el-icon :size="18">
          <component :is="isCollapse ? ElementPlusIconsVue.Expand : ElementPlusIconsVue.Fold" />
        </el-icon>
      </button>
      <el-breadcrumb separator="/" class="header-breadcrumb">
        <el-breadcrumb-item :to="{ path: '/dashboard' }">工作台</el-breadcrumb-item>
        <el-breadcrumb-item v-if="currentPageTitle && currentPageTitle !== '工作台'">
          {{ currentPageTitle }}
        </el-breadcrumb-item>
      </el-breadcrumb>
    </div>

    <div class="header-right">
      <el-tooltip content="快捷跳转菜单与主题 (Ctrl + K)" placement="bottom" :show-after="1000">
        <button
          id="tour-command-btn"
          type="button"
          class="command-trigger"
          aria-label="快捷跳转菜单与主题 (Ctrl + K)"
          @click="$emit('openCommand')"
        >
          <el-icon :size="15"><ElementPlusIconsVue.Search /></el-icon>
          <span class="command-trigger__text">快速跳转…</span>
          <kbd class="command-trigger__kbd">Ctrl K</kbd>
        </button>
      </el-tooltip>

      <div
        class="header-action-group"
        :class="{ 'is-dark': isDark }"
        :style="{ '--dock-index': activeDockIndex }"
        role="group"
        aria-label="快捷工具分段栏"
      >
        <span class="dock-backdrop" aria-hidden="true">
          <span class="dock-stars">
            <span class="dock-star star-1" />
            <span class="dock-star star-2" />
            <span class="dock-star star-3" />
            <span class="dock-star star-4" />
          </span>
        </span>
        <span class="dock-thumb" aria-hidden="true" />

        <el-tooltip content="工作台功能引导" placement="bottom" :show-after="1000">
          <button
            type="button"
            class="dock-segment-btn"
            :class="{ 'is-active': activeDockIndex === 0 }"
            aria-label="开启功能引导"
            @click="handleTourClick"
          >
            <el-icon :size="15"><ElementPlusIconsVue.Compass /></el-icon>
          </button>
        </el-tooltip>

        <LayoutThemeToggle
          :is-dark="isDark"
          :is-active="activeDockIndex === 1"
          :active-preset-id="activePresetId"
          @toggle="handleThemeToggle"
        />

        <LayoutMessagePopover
          v-model:message-tab="messageTab"
          :inbox-list="inboxList"
          :announce-list="announceList"
          :is-active="activeDockIndex === 2"
          @activate="activeDockIndex = 2"
          @show="handleMessagesShow"
          @read-inbox="$emit('readInbox', $event)"
          @read-announce="$emit('readAnnounce', $event)"
          @read-all-inbox="$emit('readAllInbox')"
          @read-all-announce="$emit('readAllAnnounce')"
        />

        <LayoutThemePicker
          :current-color="currentColor"
          :color-mode="colorMode"
          :active-preset-id="activePresetId"
          :is-active="activeDockIndex === 3"
          @activate="activeDockIndex = 3"
          @preset-select="(id, origin) => $emit('presetSelect', id, origin)"
          @color-change="$emit('colorChange', $event)"
          @color-mode-change="(mode, origin) => $emit('colorModeChange', mode, origin)"
        />
      </div>

      <div class="header-divider" aria-hidden="true" />

      <el-dropdown @command="$emit('userCommand', $event)">
        <div class="user-info" role="button" tabindex="0">
          <el-avatar :size="28" :src="headerAvatarSrc" class="header-avatar" fit="cover">
            <el-icon v-if="!headerAvatarSrc"><component :is="ElementPlusIconsVue.UserFilled" /></el-icon>
          </el-avatar>
          <span class="username">{{ nickname }}</span>
          <el-icon class="user-arrow"><component :is="ElementPlusIconsVue.ArrowDown" /></el-icon>
        </div>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="profile">个人中心</el-dropdown-item>
            <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
  </header>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import type { InboxNoticeItem } from '@/platform/messaging'
import type { AnnounceMyVO } from '@/platform/messaging'
import type { ColorMode, ThemeTransitionOrigin } from '@/shared/site/theme'
import LayoutMessagePopover from './LayoutMessagePopover.vue'
import LayoutThemePicker from './LayoutThemePicker.vue'
import LayoutThemeToggle from './LayoutThemeToggle.vue'

defineProps<{
  isCollapse: boolean
  currentPageTitle: string
  currentColor: string
  colorMode: ColorMode
  isDark: boolean
  activePresetId: string | undefined
  headerAvatarSrc: string | undefined
  nickname: string
  inboxList: InboxNoticeItem[]
  announceList: AnnounceMyVO[]
}>()

const messageTab = defineModel<string>('messageTab', { default: 'inbox' })

const emit = defineEmits<{
  toggleCollapse: []
  toggleDark: [origin?: ThemeTransitionOrigin]
  openCommand: []
  startTour: []
  loadMessages: []
  readInbox: [item: InboxNoticeItem]
  readAnnounce: [item: AnnounceMyVO]
  readAllInbox: []
  readAllAnnounce: []
  presetSelect: [presetId: string, origin?: ThemeTransitionOrigin]
  colorChange: [color: string | null]
  colorModeChange: [mode: ColorMode, origin?: ThemeTransitionOrigin]
  userCommand: [command: string]
}>()

// 胶囊分段滑块索引：默认定位至明暗模式分段（槽位 1），点击任意工位平滑滑入对应分段
const activeDockIndex = ref(1)

function handleTourClick() {
  activeDockIndex.value = 0
  emit('startTour')
}

function handleThemeToggle(origin?: ThemeTransitionOrigin) {
  activeDockIndex.value = 1
  emit('toggleDark', origin)
}

function handleMessagesShow() {
  activeDockIndex.value = 2
  emit('loadMessages')
}
</script>

<style scoped lang="scss" src="../styles/layout-header.scss"></style>
