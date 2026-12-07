<template>
  <AppBottomSheet
    :visible="visible"
    title="发起原路退款"
    :snap-points="[68, 92]"
    :initial-snap="0"
    :mask-closable="false"
    @update:visible="onVisibleChange"
  >
    <view v-if="order" class="refund-sheet">
      <!-- 订单金额摘要 -->
      <view class="refund-summary">
        <view class="refund-summary__row">
          <text class="refund-summary__label">订单编号</text>
          <text class="refund-summary__value refund-summary__mono">{{ order.orderNo }}</text>
        </view>
        <view class="refund-summary__row">
          <text class="refund-summary__label">支付渠道</text>
          <view class="refund-summary__channel">
            <PayChannelIcon :pay-type="order.payType" :size="28" />
            <text class="refund-summary__value">{{ payChannelText(order.payType) }}</text>
          </view>
        </view>
        <view class="refund-summary__row">
          <text class="refund-summary__label">订单实付</text>
          <text class="refund-summary__value refund-summary__num">
            ¥{{ formatMoney(order.amount, order.amountCents) }}
          </text>
        </view>
        <view class="refund-summary__row">
          <text class="refund-summary__label">剩余可退</text>
          <text class="refund-summary__highlight refund-summary__num">
            ¥{{ formatMoney(order.refundableAmount, order.refundableCents ?? order.amountCents) }}
          </text>
        </view>
      </view>

      <!-- 退款金额输入 -->
      <view class="refund-field">
        <view class="refund-field__head">
          <text class="refund-field__label">退款金额（元）</text>
          <text class="refund-field__req">*</text>
        </view>
        <view class="refund-amount-box" :class="{ 'is-error': !!amountError }">
          <text class="refund-amount-box__prefix">¥</text>
          <input
            :value="refundAmount"
            type="digit"
            class="refund-amount-box__input"
            :aria-invalid="amountError ? 'true' : undefined"
            placeholder="例如 0.01"
            :disabled="submitting"
            @input="onAmountInput"
          />
          <button
            class="refund-amount-box__full"
            :disabled="submitting"
            @click.stop="emit('fillFull')"
          >
            全额
          </button>
        </view>
        <view v-if="amountError" class="refund-field__error">
          <AppInlineAlert :text="amountError" tone="error" compact />
        </view>
      </view>

      <!-- 退款原因输入 -->
      <view class="refund-field">
        <view class="refund-field__head">
          <text class="refund-field__label">退款原因</text>
          <text class="refund-field__counter">{{ reason.length }}/80</text>
        </view>
        <textarea
          :value="reason"
          class="refund-reason-box"
          :class="{ 'is-error': !!reasonError }"
          :aria-invalid="reasonError ? 'true' : undefined"
          :maxlength="80"
          placeholder="请输入退款原因（不少于 2 字，最多 80 字）"
          :disabled="submitting"
          @input="onReasonInput"
        />
        <view v-if="reasonError" class="refund-field__error">
          <AppInlineAlert :text="reasonError" tone="error" compact />
        </view>
      </view>

      <AppInlineAlert
        text="确认后将向微信支付/支付宝发起原路退款，资金退回后不可撤回。"
        tone="warning"
      />
    </view>

    <template #footer>
      <view class="sheet-actions">
        <button class="sheet-btn" :disabled="submitting" @click="onVisibleChange(false)">
          取消
        </button>
        <button
          class="sheet-btn sheet-btn--danger"
          :loading="submitting"
          :disabled="submitting"
          @click="emit('confirm')"
        >
          确认原路退款
        </button>
      </view>
    </template>
  </AppBottomSheet>
</template>

<script setup lang="ts">
import AppBottomSheet from '@/shared/ui/feedback/AppBottomSheet.vue'
import AppInlineAlert from '@/shared/ui/feedback/AppInlineAlert.vue'
import PayChannelIcon from './PayChannelIcon.vue'
import type { PayOrderRecord } from '../types'
import { formatMoney, payChannelText } from '../utils/display'

const props = defineProps<{
  visible: boolean
  order: PayOrderRecord | null
  refundAmount: string
  reason: string
  submitting: boolean
  amountError?: string
  reasonError?: string
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  'update:refundAmount': [value: string]
  'update:reason': [value: string]
  fillFull: []
  confirm: []
}>()

function onVisibleChange(val: boolean) {
  if (props.submitting && !val) return
  emit('update:visible', val)
}

function onAmountInput(e: { detail?: { value?: string } }) {
  emit('update:refundAmount', e.detail?.value ?? '')
}

function onReasonInput(e: { detail?: { value?: string } }) {
  emit('update:reason', e.detail?.value ?? '')
}
</script>

<style lang="scss" scoped>
.refund-sheet {
  display: flex;
  flex-direction: column;
  gap: 24rpx;
}

.refund-summary {
  padding: 22rpx 24rpx;
  border-radius: $radius-md;
  background: $color-bg-muted;
  border: 1px solid $color-border-light;
  display: flex;
  flex-direction: column;
  gap: 14rpx;
}

.refund-summary__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
}

.refund-summary__label {
  flex-shrink: 0;
  font-size: $font-size-sm;
  color: $color-text-secondary;
}

.refund-summary__value {
  font-size: $font-size-sm;
  font-weight: $font-weight-semibold;
  color: $color-text-primary;
  text-align: right;
  word-break: break-all;
}

.refund-summary__mono {
  font-family: monospace;
  font-size: $font-size-xs;
}

.refund-summary__channel {
  display: inline-flex;
  align-items: center;
  gap: 10rpx;
}

.refund-summary__num {
  font-variant-numeric: tabular-nums;
}

.refund-summary__highlight {
  font-size: $font-size-base;
  font-weight: $font-weight-bold;
  color: $color-danger;
}

.refund-field {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
}

.refund-field__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8rpx;
}

.refund-field__label {
  font-size: $font-size-sm;
  font-weight: $font-weight-semibold;
  color: $color-text-primary;
}

.refund-field__req {
  color: $color-danger;
  font-size: $font-size-sm;
  margin-right: auto;
}

.refund-field__counter {
  font-size: $font-size-xs;
  color: $color-text-secondary;
  font-variant-numeric: tabular-nums;
}

.refund-amount-box {
  display: flex;
  align-items: center;
  gap: 12rpx;
  height: 88rpx;
  padding: 0 14rpx 0 26rpx;
  border-radius: $radius-full;
  background: $color-bg-muted;
  border: 1px solid $color-border-light;
  box-sizing: border-box;
  transition: border-color $duration-fast ease, background-color $duration-fast ease;

  &:focus-within {
    border-color: $color-primary;
    background: $color-bg-card;
  }

  &.is-error {
    border-color: rgba(239, 68, 68, 0.65);
    box-shadow: 0 0 0 3rpx rgba(239, 68, 68, 0.12);
  }
}

.refund-amount-box__prefix {
  font-size: $font-size-md;
  font-weight: $font-weight-bold;
  color: $color-text-primary;
}

.refund-amount-box__input {
  flex: 1;
  min-width: 0;
  height: 100%;
  font-size: $font-size-md;
  font-weight: $font-weight-semibold;
  color: $color-text-primary;
  font-variant-numeric: tabular-nums;
}

.refund-amount-box__full {
  flex-shrink: 0;
  height: 60rpx;
  line-height: 60rpx;
  margin: 0;
  padding: 0 26rpx;
  border-radius: $radius-full;
  background: $color-primary-muted;
  color: $color-primary;
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;

  &::after {
    border: none;
  }
}

.refund-reason-box {
  width: 100%;
  min-height: 160rpx;
  padding: 20rpx 24rpx;
  border-radius: $radius-md;
  background: $color-bg-muted;
  border: 1px solid $color-border-light;
  font-size: $font-size-sm;
  line-height: 1.55;
  color: $color-text-primary;
  box-sizing: border-box;

  &.is-error {
    border-color: rgba(239, 68, 68, 0.65);
  }
}

.refund-field__error {
  margin-top: 2rpx;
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

