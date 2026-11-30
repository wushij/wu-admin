<template>
  <AppBottomSheet
    :visible="visible"
    title="手动封禁风险主体"
    :snap-points="[58, 84]"
    :mask-closable="false"
    @update:visible="emit('update:visible', $event)"
  >
    <view class="block-form">
      <text class="block-form__label">目标主体</text>
      <input
        :value="principal"
        class="block-form__input"
        :class="{ 'is-error': !!principalError }"
        :aria-invalid="principalError ? 'true' : undefined"
        placeholder="用户 ID 或 IP，例如 user:12 / 1.2.3.100"
        @input="onPrincipalInput"
      />
      <view v-if="principalError" class="block-form__error">
        <AppInlineAlert :text="principalError" tone="error" compact />
      </view>

      <text class="block-form__label">封禁时长</text>
      <view class="block-form__input block-form__input--picker" @click="emit('pick-duration')">
        <text>{{ durationLabel }}</text>
        <IconFont name="arrow" :size="26" color="#94a3b8" />
      </view>

      <text class="block-form__label">封禁原因</text>
      <input
        :value="reason"
        class="block-form__input"
        placeholder="例如：恶意扫描 / 批量刷接口"
        @input="onReasonInput"
      />
    </view>

    <template #footer>
      <view class="sheet-actions">
        <button class="sheet-btn" :disabled="blocking" @click="emit('update:visible', false)">
          取消
        </button>
        <button
          class="sheet-btn sheet-btn--danger"
          :loading="blocking"
          :disabled="blocking"
          @click="emit('confirm')"
        >
          确认封禁
        </button>
      </view>
    </template>
  </AppBottomSheet>
</template>

<script setup lang="ts">
import AppBottomSheet from '@/components/base/AppBottomSheet/index.vue'
import AppInlineAlert from '@/components/base/AppInlineAlert/index.vue'
import IconFont from '@/components/base/IconFont/index.vue'

defineProps<{
  visible: boolean
  principal: string
  durationLabel: string
  reason: string
  blocking: boolean
  principalError?: string
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  'update:principal': [value: string]
  'update:reason': [value: string]
  'pick-duration': []
  confirm: []
}>()

function onPrincipalInput(e: { detail?: { value?: string } }) {
  emit('update:principal', e.detail?.value ?? '')
}

function onReasonInput(e: { detail?: { value?: string } }) {
  emit('update:reason', e.detail?.value ?? '')
}
</script>

<style lang="scss" scoped>
.block-form__label {
  display: block;
  margin: 22rpx 0 10rpx;
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;
  color: $color-text-secondary;

  &:first-child {
    margin-top: 6rpx;
  }
}

.block-form__input {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  height: 84rpx;
  padding: 0 28rpx;
  border: 1px solid $color-border-light;
  border-radius: $radius-full;
  background: $color-bg-muted;
  font-size: $font-size-sm;
  color: $color-text-primary;
  box-sizing: border-box;
  transition: border-color $duration-fast ease, background-color $duration-fast ease;

  &:focus,
  &:focus-within {
    border-color: $color-primary;
    background: $color-bg-card;
  }

  &.is-error {
    border-color: rgba(239, 68, 68, 0.65);
    box-shadow: 0 0 0 3rpx rgba(239, 68, 68, 0.12);
  }
}

.block-form__input--picker {
  cursor: pointer;
}

.block-form__error {
  margin-top: 12rpx;
}

.sheet-actions {
  display: flex;
  gap: 16rpx;
}

.sheet-btn {
  flex: 1;
  height: 84rpx;
  line-height: 84rpx;
  margin: 0;
  border-radius: $radius-full;
  background: $color-bg-muted;
  color: $color-text-regular;
  font-size: $font-size-sm;
  font-weight: $font-weight-semibold;
  transition: transform $duration-fast $ease-out, opacity $duration-fast ease;

  &::after {
    border: none;
  }

  &:active {
    transform: scale(0.97);
    opacity: 0.9;
  }
}

.sheet-btn--danger {
  background: linear-gradient(135deg, #ef4444, #dc2626);
  color: #fff;
  box-shadow: 0 8rpx 20rpx rgba(239, 68, 68, 0.24);
}
</style>
