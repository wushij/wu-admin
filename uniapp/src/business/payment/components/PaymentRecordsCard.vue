<template>
  <view class="pay-records-list" :class="{ 'pay-records-list--embedded': embedded }">
    <template v-for="(order, idx) in orders" :key="order.orderNo">
      <view
        v-if="embedded"
        class="pay-row"
        :class="{ 'pay-row--last': idx === orders.length - 1 }"
        @click="emit('detail', order)"
      >
        <view class="pay-row__top">
          <view class="pay-card__head">
            <PayChannelIcon :pay-type="order.payType" :size="30" />
            <text class="pay-card__no ellipsis">{{ order.orderNo }}</text>
          </view>
          <StatusTag :label="orderStatusText(order.status)" :effect="orderStatusEffect(order.status)" />
        </view>

        <view class="pay-row__mid">
          <text class="pay-card__sub">{{ formatOrderTime(order.createTime) }}</text>
          <text class="pay-card__amount">¥{{ formatMoney(order.amount, order.amountCents) }}</text>
        </view>

        <view class="pay-row__foot">
          <view class="pay-row__meta-left">
            <text v-if="(order.refundedCents ?? 0) > 0" class="pay-card__refund-pill">
              已退 ¥{{ formatMoney(order.refundedAmount, order.refundedCents) }}
            </text>
            <text v-else class="pay-card__channel-text">{{ payChannelText(order.payType) }}</text>
          </view>

          <view class="pay-card__actions" @click.stop>
            <button
              v-if="canEdit && (order.status === 'PENDING' || order.status === 'REFUNDING')"
              class="pay-card__btn"
              :loading="syncingOrderNo === order.orderNo"
              :disabled="syncingOrderNo === order.orderNo"
              @click.stop="emit('sync', order)"
            >
              {{ order.status === 'PENDING' ? '查单' : '同步' }}
            </button>
            <button
              v-if="canEdit && order.refundable"
              class="pay-card__btn pay-card__btn--danger"
              @click.stop="emit('refund', order)"
            >
              退款
            </button>
            <button
              class="pay-card__btn pay-card__btn--neutral"
              @click.stop="emit('detail', order)"
            >
              详情
            </button>
          </view>
        </view>
      </view>

      <ListCard v-else @click="emit('detail', order)">
        <view class="list-card__top">
          <view class="pay-card__head">
            <PayChannelIcon :pay-type="order.payType" :size="30" />
            <text class="pay-card__no ellipsis">{{ order.orderNo }}</text>
          </view>
          <StatusTag :label="orderStatusText(order.status)" :effect="orderStatusEffect(order.status)" />
        </view>

        <view class="pay-row__mid">
          <text class="pay-card__sub">{{ formatOrderTime(order.createTime) }}</text>
          <text class="pay-card__amount">¥{{ formatMoney(order.amount, order.amountCents) }}</text>
        </view>

        <view class="pay-row__foot">
          <view class="pay-row__meta-left">
            <text v-if="(order.refundedCents ?? 0) > 0" class="pay-card__refund-pill">
              已退 ¥{{ formatMoney(order.refundedAmount, order.refundedCents) }}
            </text>
            <text v-else class="pay-card__channel-text">{{ payChannelText(order.payType) }}</text>
          </view>

          <view class="pay-card__actions" @click.stop>
            <button
              v-if="canEdit && (order.status === 'PENDING' || order.status === 'REFUNDING')"
              class="pay-card__btn"
              :loading="syncingOrderNo === order.orderNo"
              :disabled="syncingOrderNo === order.orderNo"
              @click.stop="emit('sync', order)"
            >
              {{ order.status === 'PENDING' ? '查单' : '同步' }}
            </button>
            <button
              v-if="canEdit && order.refundable"
              class="pay-card__btn pay-card__btn--danger"
              @click.stop="emit('refund', order)"
            >
              退款
            </button>
            <button
              class="pay-card__btn pay-card__btn--neutral"
              @click.stop="emit('detail', order)"
            >
              详情
            </button>
          </view>
        </view>
      </ListCard>
    </template>
    <view v-if="!orders.length" class="pay-records-empty">
      <EmptyState title="暂无支付记录" icon="balance-list-o" />
    </view>
  </view>
</template>

<script setup lang="ts">
import ListCard from '@/shared/ui/lists/ListCard.vue'
import EmptyState from '@/shared/ui/primitives/EmptyState.vue'
import StatusTag from '@/shared/ui/primitives/StatusTag.vue'
import { formatDateTime } from '@/shared/utils/format'
import PayChannelIcon from './PayChannelIcon.vue'
import type { PayOrderRecord } from '../types'
import {
  formatMoney,
  orderStatusEffect,
  orderStatusText,
  payChannelText,
} from '../utils/display'

withDefaults(
  defineProps<{
    orders: PayOrderRecord[]
    canEdit: boolean
    syncingOrderNo: string
    embedded?: boolean
  }>(),
  {
    embedded: false,
  },
)

const emit = defineEmits<{
  sync: [order: PayOrderRecord]
  refund: [order: PayOrderRecord]
  detail: [order: PayOrderRecord]
}>()

function formatOrderTime(time?: string): string {
  if (!time) return '—'
  return formatDateTime(time, true) || time
}
</script>

<style lang="scss" scoped>
.pay-records-list {
  display: flex;
  flex-direction: column;
}

.pay-records-list--embedded {
  background: $color-bg-card;
}

.pay-row {
  padding: 24rpx 28rpx;
  border-bottom: 1px solid $color-border-light;
  transition: background-color $duration-fast ease;

  &:active {
    background: $color-bg-muted;
  }

  &--last {
    border-bottom: none;
  }
}

.pay-row__top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
}

.pay-card__head {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 12rpx;
}

.pay-card__no {
  flex: 1;
  min-width: 0;
  font-family: monospace;
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;
  color: $color-text-primary;
}

.pay-row__mid {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 12rpx;
}

.pay-card__sub {
  font-size: $font-size-xs;
  color: $color-text-secondary;
  font-variant-numeric: tabular-nums;
}

.pay-card__amount {
  font-size: $font-size-base;
  font-weight: $font-weight-bold;
  color: $color-text-primary;
  font-variant-numeric: tabular-nums;
}

.pay-row__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 14rpx;
}

.pay-row__meta-left {
  display: flex;
  align-items: center;
  min-width: 0;
}

.pay-card__channel-text {
  font-size: $font-size-xs;
  color: $color-text-secondary;
}

.pay-card__refund-pill {
  display: inline-flex;
  align-items: center;
  padding: 4rpx 14rpx;
  border-radius: $radius-full;
  background: $color-danger-bg;
  color: $color-danger;
  font-size: 20rpx;
  font-weight: $font-weight-semibold;
  font-variant-numeric: tabular-nums;
}

.pay-card__actions {
  display: flex;
  justify-content: flex-end;
  gap: 12rpx;
  flex-shrink: 0;
}

.pay-card__btn {
  margin: 0;
  padding: 4rpx 24rpx;
  border-radius: $radius-full;
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;
  color: $color-primary;
  background: $color-primary-muted;
  border: none;
  line-height: 1.65;

  &::after {
    border: none;
  }
}

.pay-card__btn--danger {
  color: $color-danger;
  background: $color-danger-bg;
}

.pay-card__btn--neutral {
  color: $color-text-regular;
  background: $color-bg-muted;
}

.pay-records-empty {
  padding: 20rpx 0;
}
</style>
