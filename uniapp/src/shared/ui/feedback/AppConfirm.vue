<template>
  <view v-if="visible" class="app-confirm" @touchmove.stop.prevent>
    <view class="app-confirm__mask" @tap.stop="onMaskTap" />
    <view class="app-confirm__panel" role="alertdialog" aria-modal="true" @tap.stop>
      <view v-if="tone === 'danger'" class="app-confirm__badge" aria-hidden="true">
        <svg viewBox="0 0 24 24" class="app-confirm__badge-svg" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z" />
          <line x1="12" y1="9" x2="12" y2="13" />
          <line x1="12" y1="17" x2="12.01" y2="17" />
        </svg>
      </view>
      <text v-if="title" class="app-confirm__title">{{ title }}</text>
      <text
        v-if="content"
        class="app-confirm__content"
        :class="{ 'app-confirm__content--left': contentAlign === 'left' }"
      >{{ content }}</text>
      <input
        v-if="editable"
        v-model="inputValue"
        class="app-confirm__input"
        :password="inputType === 'password'"
        :placeholder="placeholderText || '请输入'"
        placeholder-class="app-confirm__placeholder"
        :maxlength="200"
        :focus="inputFocused"
        confirm-type="done"
        @confirm="onConfirm"
      />
      <view class="app-confirm__actions" :class="{ 'app-confirm__actions--solo': showCancel === false }">
        <view v-if="showCancel !== false" class="app-confirm__btn app-confirm__btn--ghost" @tap.stop="onCancel">
          {{ cancelText }}
        </view>
        <view
          class="app-confirm__btn"
          :class="[
            tone === 'danger' ? 'app-confirm__btn--danger' : 'app-confirm__btn--primary',
            { 'is-submitting': submitting },
          ]"
          @tap.stop="onConfirm"
        >
          {{ confirmText }}
        </view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import type { ConfirmTone } from '@/shared/ui/feedback/stores/dialog'

const props = withDefaults(
  defineProps<{
    visible: boolean
    title?: string
    content: string
    confirmText?: string
    cancelText?: string
    tone?: ConfirmTone
    maskClosable?: boolean
    editable?: boolean
    placeholderText?: string
    inputType?: 'text' | 'password'
    inputValue?: string
    showCancel?: boolean
    contentAlign?: 'left' | 'center'
  }>(),
  {
    maskClosable: true,
  },
)

const emit = defineEmits<{
  confirm: []
  cancel: []
  'update:inputValue': [value: string]
}>()

const inputValue = computed({
  get: () => props.inputValue || '',
  set: (value: string) => emit('update:inputValue', value),
})

/** 可编辑弹窗打开后自动聚焦输入框；延时避开入场动画，避免键盘顶动弹窗 */
const inputFocused = ref(false)
const submitting = ref(false)
let focusTimer: ReturnType<typeof setTimeout> | null = null

function clearFocusTimer() {
  if (focusTimer) {
    clearTimeout(focusTimer)
    focusTimer = null
  }
}

watch(
  () => props.visible,
  (visible) => {
    clearFocusTimer()
    inputFocused.value = false
    submitting.value = false
    if (!visible || !props.editable) return
    nextTick(() => {
      focusTimer = setTimeout(() => {
        inputFocused.value = true
        focusTimer = null
      }, 240)
    })
  },
  { immediate: true },
)

onBeforeUnmount(clearFocusTimer)

function onConfirm() {
  if (submitting.value) return
  submitting.value = true
  emit('confirm')
}

function onCancel() {
  if (submitting.value) return
  emit('cancel')
}

function onMaskTap() {
  if (props.maskClosable === false) return
  onCancel()
}
</script>

<style lang="scss" scoped>

.app-confirm {
  position: fixed;
  inset: 0;
  z-index: 2000;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48rpx;
  box-sizing: border-box;
}

.app-confirm__mask {
  position: absolute;
  inset: 0;
  background: rgba(15, 23, 42, 0.46);
  backdrop-filter: blur(8px);
}

.app-confirm__panel {
  position: relative;
  z-index: 1;
  width: 100%;
  max-width: 620rpx;
  padding: 44rpx 36rpx 36rpx;
  border-radius: 32rpx;
  background: $color-bg-card;
  box-shadow: 0 24rpx 64rpx rgba(15, 23, 42, 0.18);
  animation: confirm-in $duration-normal $ease-out;
}

.app-confirm__badge {
  width: 84rpx;
  height: 84rpx;
  margin: 0 auto 20rpx;
  border-radius: 50%;
  background: $color-danger-bg;
  color: $color-danger;
  display: flex;
  align-items: center;
  justify-content: center;
}

.app-confirm__badge-svg {
  width: 42rpx;
  height: 42rpx;
}

.app-confirm__title {
  display: block;
  text-align: center;
  font-size: $font-size-lg;
  font-weight: $font-weight-bold;
  color: $color-text-primary;
}

.app-confirm__content {
  display: block;
  margin-top: 20rpx;
  text-align: center;
  font-size: $font-size-base;
  color: $color-text-secondary;
  line-height: 1.65;
  white-space: pre-line;

  &--left {
    text-align: left;
    padding: 24rpx;
    border-radius: $radius-md;
    background: $color-bg-muted;
    color: $color-text-regular;
  }
}

.app-confirm__input {
  display: block;
  width: 100%;
  height: 88rpx;
  margin-top: 28rpx;
  padding: 0 28rpx;
  box-sizing: border-box;
  border: 1px solid $color-border;
  border-radius: $radius-full;
  background: $color-bg-card;
  font-family: inherit;
  font-size: $font-size-md;
  color: $color-text-primary;
}

.app-confirm__placeholder {
  color: $color-text-placeholder;
  font-size: $font-size-md;
}

.app-confirm__actions {
  display: flex;
  gap: 20rpx;
  margin-top: 36rpx;

  &--solo .app-confirm__btn {
    flex: 1;
  }
}

.app-confirm__btn {
  flex: 1;
  height: 84rpx;
  line-height: 84rpx;
  text-align: center;
  border-radius: $radius-full;
  font-size: $font-size-base;
  font-weight: $font-weight-semibold;
  transition: transform $duration-fast $ease-out, opacity $duration-fast ease;

  &:active {
    transform: scale(0.97);
    opacity: 0.9;
  }

  &.is-submitting {
    opacity: 0.65;
  }
}

.app-confirm__btn--ghost {
  color: $color-text-regular;
  background: $color-bg-muted;
}

.app-confirm__btn--primary {
  color: #fff;
  background: linear-gradient(135deg, #4f46e5, #6366f1);
  box-shadow: 0 10rpx 24rpx rgba(79, 70, 229, 0.28);
}

.app-confirm__btn--danger {
  color: #fff;
  background: linear-gradient(135deg, #ef4444, #f87171);
  box-shadow: 0 10rpx 24rpx rgba(239, 68, 68, 0.24);
}

@keyframes confirm-in {
  from {
    opacity: 0;
    transform: scale(0.94) translateY(12rpx);
  }
  to {
    opacity: 1;
    transform: scale(1) translateY(0);
  }
}
</style>
