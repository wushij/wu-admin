<template>
  <view
    v-if="snackbarState.visible"
    class="app-snackbar-wrap"
    :style="wrapStyle"
    role="status"
    aria-live="polite"
  >
    <view class="app-snackbar" :class="`app-snackbar--${snackbarState.tone}`">
      <view class="app-snackbar__dot" aria-hidden="true" />
      <text class="app-snackbar__msg">{{ snackbarState.message }}</text>
      <button
        v-if="snackbarState.actionText"
        class="app-snackbar__action"
        :disabled="snackbarState.busy"
        @tap.stop="onActionTap"
      >
        {{ snackbarState.busy ? '处理中' : snackbarState.actionText }}
      </button>
    </view>
  </view>
</template>

<script setup lang="ts">
import { ROUTES } from '@/shared/contracts/routes'
import { computed } from 'vue'
import { snackbarState, triggerSnackbarAction } from '@/shared/ui/feedback/stores/snackbar'

const TAB_BAR_ROUTES = new Set<string>([
  ROUTES.TABS.HOME,
  ROUTES.TABS.WORK,
  ROUTES.TABS.MESSAGE,
  ROUTES.TABS.MINE,
])

const isTabPage = computed(() => {
  // 依赖 visible 变化时重算当前路由
  if (!snackbarState.visible) return false
  const pages = getCurrentPages()
  const current = pages[pages.length - 1]
  return current?.route ? TAB_BAR_ROUTES.has(current.route) : false
})

const wrapStyle = computed(() => {
  const base = snackbarState.bottomOffset ?? (isTabPage.value ? 168 : 44)
  return {
    bottom: `calc(${base}rpx + env(safe-area-inset-bottom))`,
  }
})

function onActionTap() {
  void triggerSnackbarAction()
}
</script>

<style lang="scss" scoped>
.app-snackbar-wrap {
  position: fixed;
  left: 24rpx;
  right: 24rpx;
  z-index: 2100;
  display: flex;
  justify-content: center;
  pointer-events: none;
}

.app-snackbar {
  pointer-events: auto;
  display: flex;
  align-items: center;
  gap: 16rpx;
  width: 100%;
  max-width: 680rpx;
  min-height: 88rpx;
  padding: 14rpx 20rpx 14rpx 26rpx;
  box-sizing: border-box;
  border-radius: $radius-full;
  background: rgba(15, 23, 42, 0.94);
  backdrop-filter: blur(16px);
  -webkit-backdrop-filter: blur(16px);
  border: 1px solid rgba(255, 255, 255, 0.12);
  box-shadow: 0 16rpx 40rpx rgba(15, 23, 42, 0.26);
  animation: snackbar-in $duration-normal $ease-out;
}

.app-snackbar__dot {
  width: 14rpx;
  height: 14rpx;
  border-radius: 50%;
  flex-shrink: 0;
  background: #818cf8;
}

.app-snackbar--success .app-snackbar__dot {
  background: $color-success;
}

.app-snackbar--warning .app-snackbar__dot {
  background: $color-warning;
}

.app-snackbar--danger .app-snackbar__dot {
  background: $color-danger;
}

.app-snackbar__msg {
  flex: 1;
  min-width: 0;
  font-size: $font-size-sm;
  font-weight: 500;
  color: #f8fafc;
  line-height: 1.45;
}

.app-snackbar__action {
  flex-shrink: 0;
  height: 56rpx;
  line-height: 56rpx;
  padding: 0 24rpx;
  margin: 0;
  border-radius: $radius-full;
  background: rgba(255, 255, 255, 0.14);
  border: 1px solid rgba(255, 255, 255, 0.18);
  color: #a5b4fc;
  font-size: $font-size-sm;
  font-weight: $font-weight-semibold;
  transition: transform $duration-fast $ease-out, background-color $duration-fast ease;

  &::after {
    border: none;
  }

  &:active {
    transform: scale(0.95);
    background: rgba(255, 255, 255, 0.22);
  }
}

@keyframes snackbar-in {
  from {
    opacity: 0;
    transform: translateY(24rpx) scale(0.96);
  }
  to {
    opacity: 1;
    transform: translateY(0) scale(1);
  }
}
</style>
