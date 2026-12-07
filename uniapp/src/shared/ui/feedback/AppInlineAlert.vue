<template>
  <view
    v-if="text || $slots.default"
    class="inline-alert"
    :class="[
      `inline-alert--${tone}`,
      { 'inline-alert--compact': compact },
    ]"
    role="alert"
  >
    <view class="inline-alert__icon" aria-hidden="true">
      <svg
        v-if="tone === 'success'"
        viewBox="0 0 24 24"
        class="inline-alert__svg"
        fill="none"
        stroke="currentColor"
        stroke-width="2"
        stroke-linecap="round"
        stroke-linejoin="round"
      >
        <circle cx="12" cy="12" r="10" />
        <polyline points="9 12 11.5 14.5 15.5 9.5" />
      </svg>
      <svg
        v-else-if="tone === 'warning' || tone === 'error'"
        viewBox="0 0 24 24"
        class="inline-alert__svg"
        fill="none"
        stroke="currentColor"
        stroke-width="2"
        stroke-linecap="round"
        stroke-linejoin="round"
      >
        <circle cx="12" cy="12" r="10" />
        <line x1="12" y1="8" x2="12" y2="12" />
        <line x1="12" y1="16" x2="12.01" y2="16" />
      </svg>
      <svg
        v-else
        viewBox="0 0 24 24"
        class="inline-alert__svg"
        fill="none"
        stroke="currentColor"
        stroke-width="2"
        stroke-linecap="round"
        stroke-linejoin="round"
      >
        <circle cx="12" cy="12" r="10" />
        <line x1="12" y1="16" x2="12" y2="12" />
        <line x1="12" y1="8" x2="12.01" y2="8" />
      </svg>
    </view>
    <view class="inline-alert__body">
      <slot>
        <text class="inline-alert__text">{{ text }}</text>
      </slot>
    </view>
  </view>
</template>

<script setup lang="ts">
withDefaults(
  defineProps<{
    text?: string
    tone?: 'info' | 'success' | 'warning' | 'error'
    compact?: boolean
  }>(),
  {
    tone: 'info',
    compact: false,
  },
)
</script>

<style lang="scss" scoped>
.inline-alert {
  display: flex;
  align-items: flex-start;
  gap: 14rpx;
  padding: 20rpx 24rpx;
  border-radius: $radius-md;
  background: $color-primary-muted;
  border: 1px solid rgba(79, 70, 229, 0.2);
  color: $color-primary;
}

.inline-alert--compact {
  padding: 10rpx 16rpx;
  gap: 10rpx;
  border-radius: $radius-sm;
}

.inline-alert--success {
  background: $color-success-bg;
  border-color: rgba(16, 185, 129, 0.28);
  color: #047857;
}

.inline-alert--warning {
  background: $color-warning-bg;
  border-color: rgba(245, 158, 11, 0.3);
  color: #b45309;
}

.inline-alert--error {
  background: $color-danger-bg;
  border-color: rgba(239, 68, 68, 0.28);
  color: #dc2626;
}

.inline-alert__icon {
  flex-shrink: 0;
  width: 32rpx;
  height: 32rpx;
  margin-top: 2rpx;
  display: flex;
  align-items: center;
  justify-content: center;
}

.inline-alert--compact .inline-alert__icon {
  width: 28rpx;
  height: 28rpx;
  margin-top: 4rpx;
}

.inline-alert__svg {
  width: 100%;
  height: 100%;
}

.inline-alert__body {
  flex: 1;
  min-width: 0;
}

.inline-alert__text {
  display: block;
  font-size: $font-size-sm;
  line-height: 1.5;
  color: inherit;
}

.inline-alert--compact .inline-alert__text {
  font-size: $font-size-xs;
  line-height: 1.45;
}
</style>
