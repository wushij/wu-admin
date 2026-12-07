<template>
  <AppBottomSheet
    :visible="visible"
    title="订单与退款明细"
    :snap-points="[68, 92]"
    :initial-snap="0"
    @update:visible="emit('update:visible', $event)"
  >
    <view v-if="order" class="detail-sheet">
      <!-- 订单基础信息 -->
      <view class="detail-card">
        <view class="detail-row">
          <text class="detail-row__label">订单号</text>
          <text class="detail-row__value detail-row__mono">{{ order.orderNo }}</text>
        </view>
        <view class="detail-row">
          <text class="detail-row__label">支付渠道</text>
          <view class="detail-row__channel">
            <PayChannelIcon :pay-type="order.payType" :size="28" />
            <text class="detail-row__value">{{ payChannelText(order.payType) }}</text>
          </view>
        </view>
        <view class="detail-row">
          <text class="detail-row__label">订单状态</text>
          <StatusTag :label="orderStatusText(order.status)" :effect="orderStatusEffect(order.status)" />
        </view>
        <view class="detail-row">
          <text class="detail-row__label">实付金额</text>
          <text class="detail-row__value detail-row__num">
            ¥{{ formatMoney(order.amount, order.amountCents) }}
          </text>
        </view>
        <view class="detail-row">
          <text class="detail-row__label">已退 / 可退</text>
          <text class="detail-row__value detail-row__num">
            ¥{{ formatMoney(order.refundedAmount, order.refundedCents) }}
            / ¥{{ formatMoney(order.refundableAmount, order.refundableCents) }}
          </text>
        </view>
        <view class="detail-row">
          <text class="detail-row__label">第三方交易号</text>
          <text class="detail-row__value detail-row__mono">{{ order.transactionId || '—' }}</text>
        </view>
        <view class="detail-row">
          <text class="detail-row__label">创建时间</text>
          <text class="detail-row__value">{{ order.createTime || '—' }}</text>
        </view>
        <view class="detail-row detail-row--last">
          <text class="detail-row__label">支付时间</text>
          <text class="detail-row__value">{{ order.paidTime || '—' }}</text>
        </view>
      </view>

      <!-- 退款记录明细头部 -->
      <view class="refunds-head">
        <text class="refunds-head__title">退款记录明细</text>
        <view class="refunds-head__actions">
          <button
            v-if="canEdit && (order.status === 'PENDING' || order.status === 'REFUNDING')"
            class="mini-pill-btn"
            :loading="syncingOrderNo === order.orderNo"
            :disabled="syncingOrderNo === order.orderNo"
            @click="emit('syncOrder', order)"
          >
            刷新订单状态
          </button>
          <button
            v-if="canEdit && order.refundable"
            class="mini-pill-btn mini-pill-btn--danger"
            @click="emit('refund', order)"
          >
            发起原路退款
          </button>
        </view>
      </view>

      <!-- 退款记录列表 -->
      <view v-if="loading && !refunds.length" class="refunds-loading">
        <text>正在同步订单与退款记录...</text>
      </view>
      <view v-else-if="refunds.length" class="refunds-list">
        <view v-for="row in refunds" :key="row.refundNo" class="refund-item">
          <view class="refund-item__top">
            <text class="refund-item__no">{{ row.refundNo }}</text>
            <StatusTag :label="refundStatusText(row.status)" :effect="refundStatusEffect(row.status)" />
          </view>

          <view class="refund-item__mid">
            <text class="refund-item__amount">¥{{ formatMoney(row.refundAmount, row.refundCents) }}</text>
            <text class="refund-item__time">{{ row.createTime || '—' }}</text>
          </view>

          <text
            class="refund-item__reason"
            :class="{ 'is-fail': !!row.failMsg }"
          >
            {{ row.failMsg || row.reason || '—' }}
          </text>

          <view v-if="row.refundedTime || (canEdit && (row.status === 'PROCESSING' || row.status === 'FAILED'))" class="refund-item__foot">
            <text class="refund-item__done-time">
              {{ row.refundedTime ? `到账时间：${row.refundedTime}` : '' }}
            </text>
            <view class="refund-item__btns">
              <button
                v-if="canEdit && row.status === 'PROCESSING'"
                class="mini-pill-btn"
                :loading="refundActionLoadingNo === row.refundNo"
                :disabled="refundActionLoadingNo === row.refundNo"
                @click="emit('syncRefund', row)"
              >
                同步
              </button>
              <button
                v-else-if="canEdit && row.status === 'FAILED'"
                class="mini-pill-btn mini-pill-btn--danger"
                :loading="refundActionLoadingNo === row.refundNo"
                :disabled="refundActionLoadingNo === row.refundNo"
                @click="emit('retryRefund', row)"
              >
                重试
              </button>
            </view>
          </view>
        </view>
      </view>
      <EmptyState v-else title="暂无退款记录" icon="balance-list-o" />
    </view>

    <template #footer>
      <view class="sheet-actions">
        <button class="sheet-btn" @click="emit('update:visible', false)">关闭</button>
      </view>
    </template>
  </AppBottomSheet>
</template>

<script setup lang="ts">
import AppBottomSheet from '@/shared/ui/feedback/AppBottomSheet.vue'
import EmptyState from '@/shared/ui/primitives/EmptyState.vue'
import StatusTag from '@/shared/ui/primitives/StatusTag.vue'
import PayChannelIcon from './PayChannelIcon.vue'
import type { PayOrderRecord, PayRefundRecord } from '../types'
import {
  formatMoney,
  orderStatusEffect,
  orderStatusText,
  payChannelText,
  refundStatusEffect,
  refundStatusText,
} from '../utils/display'

defineProps<{
  visible: boolean
  canEdit: boolean
  loading: boolean
  order: PayOrderRecord | null
  refunds: PayRefundRecord[]
  syncingOrderNo: string
  refundActionLoadingNo: string
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  syncOrder: [order: PayOrderRecord]
  refund: [order: PayOrderRecord]
  syncRefund: [refund: PayRefundRecord]
  retryRefund: [refund: PayRefundRecord]
}>()
</script>

<style lang="scss" scoped>
.detail-sheet {
  display: flex;
  flex-direction: column;
  gap: 24rpx;
}

.detail-card {
  padding: 6rpx 24rpx;
  border-radius: $radius-md;
  background: $color-bg-muted;
  border: 1px solid $color-border-light;
}

.detail-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20rpx;
  padding: 18rpx 0;
  border-bottom: 1px solid $color-border-light;
}

.detail-row--last {
  border-bottom: none;
}

.detail-row__label {
  flex-shrink: 0;
  font-size: $font-size-sm;
  color: $color-text-secondary;
}

.detail-row__value {
  flex: 1;
  font-size: $font-size-sm;
  color: $color-text-primary;
  text-align: right;
  word-break: break-all;
}

.detail-row__channel {
  display: inline-flex;
  align-items: center;
  gap: 8rpx;
}

.detail-row__mono {
  font-family: monospace;
  font-size: $font-size-xs;
}

.detail-row__num {
  font-weight: $font-weight-semibold;
  font-variant-numeric: tabular-nums;
}

.refunds-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
}

.refunds-head__title {
  font-size: $font-size-base;
  font-weight: $font-weight-bold;
  color: $color-text-primary;
}

.refunds-head__actions {
  display: flex;
  align-items: center;
  gap: 12rpx;
}

.mini-pill-btn {
  margin: 0;
  height: 56rpx;
  line-height: 56rpx;
  padding: 0 24rpx;
  border-radius: $radius-full;
  background: $color-primary-muted;
  color: $color-primary;
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;

  &::after {
    border: none;
  }
}

.mini-pill-btn--danger {
  background: $color-danger-bg;
  color: $color-danger;
}

.refunds-loading {
  padding: 40rpx 0;
  text-align: center;
  font-size: $font-size-sm;
  color: $color-text-secondary;
}

.refunds-list {
  display: flex;
  flex-direction: column;
  gap: 16rpx;
}

.refund-item {
  padding: 20rpx 24rpx;
  border-radius: $radius-md;
  background: $color-bg-muted;
  border: 1px solid $color-border-light;
}

.refund-item__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
}

.refund-item__no {
  flex: 1;
  min-width: 0;
  font-family: monospace;
  font-size: $font-size-xs;
  color: $color-text-primary;
  word-break: break-all;
}

.refund-item__mid {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 12rpx;
}

.refund-item__amount {
  font-size: $font-size-md;
  font-weight: $font-weight-bold;
  color: $color-text-primary;
  font-variant-numeric: tabular-nums;
}

.refund-item__time {
  font-size: $font-size-xs;
  color: $color-text-secondary;
}

.refund-item__reason {
  display: block;
  margin-top: 10rpx;
  font-size: $font-size-xs;
  color: $color-text-secondary;
  line-height: 1.5;

  &.is-fail {
    color: $color-danger;
  }
}

.refund-item__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 14rpx;
}

.refund-item__done-time {
  font-size: $font-size-xs;
  color: $color-text-secondary;
}

.refund-item__btns {
  display: flex;
  gap: 12rpx;
}

.sheet-actions {
  display: flex;
}

.sheet-btn {
  flex: 1;
  height: 80rpx;
  line-height: 80rpx;
  margin: 0;
  border-radius: $radius-full;
  background: $color-bg-muted;
  color: $color-text-regular;
  font-size: $font-size-sm;
  font-weight: $font-weight-semibold;

  &::after {
    border: none;
  }
}
</style>
