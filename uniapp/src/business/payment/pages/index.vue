<template>
  <PermissionBlock v-if="!allowed" />
  <view v-else class="page-padded page-list pay-records-page">
    <ModuleDarkHero
      title="支付与退款记录"
      subtitle="支持按订单号、渠道与状态检索及原路退款"
      icon="balance-list-o"
      theme="config"
      :count="orderPageTotal"
      count-label="笔订单"
    />

    <scroll-view scroll-y class="page-list__scroll" @scrolltolower="loadMoreOrderPage">
      <MonitorPanel title="筛选条件">
        <SearchBar
          v-model="orderSearch.orderNo"
          placeholder="搜索订单号"
          @search="applySearch"
        />

        <view class="filter-group">
          <text class="filter-group__label">支付渠道</text>
          <view class="filter-picker-select" @click="channelSheetVisible = true">
            <text class="filter-picker-select__text">{{ channelLabel }}</text>
            <text class="filter-picker-select__arrow">▾</text>
          </view>
        </view>

        <view class="filter-group">
          <text class="filter-group__label">订单状态</text>
          <view class="filter-picker-select" @click="statusSheetVisible = true">
            <text class="filter-picker-select__text">{{ statusLabel }}</text>
            <text class="filter-picker-select__arrow">▾</text>
          </view>
        </view>

        <view class="filter-actions">
          <button class="filter-btn" @click="onReset">重置</button>
          <button class="filter-btn filter-btn--primary" @click="applySearch">搜索</button>
        </view>
      </MonitorPanel>

      <MonitorPanel title="订单列表">
        <template #extra>
          <text class="pay-records-refresh" @click="applySearch">
            {{ orderPageLoading ? '刷新中' : '刷新' }}
          </text>
        </template>

        <ListLoading v-if="orderPageLoading && !orderPageList.length" />
        <template v-else>
          <PaymentRecordsCard
            :orders="orderPageList"
            :can-edit="canEdit"
            :syncing-order-no="paySyncingOrderNo"
            @sync="syncPayOrderAction"
            @refund="openRefundModal"
            @detail="openOrderDetail"
          />
          <ListFooter
            v-if="orderPageList.length"
            :loading="orderPageLoading"
            :finished="orderPageFinished"
            :empty="orderPageEmpty"
          />
        </template>
      </MonitorPanel>
    </scroll-view>

    <PaymentDetailSheet
      v-model:visible="showDetailSheet"
      :can-edit="canEdit"
      :loading="detailLoading"
      :order="detailOrder"
      :refunds="detailRefunds"
      :syncing-order-no="paySyncingOrderNo"
      :refund-action-loading-no="refundActionLoadingNo"
      @sync-order="syncPayOrderAction"
      @refund="openRefundModal"
      @sync-refund="handleSyncRefund"
      @retry-refund="handleRetryRefund"
    />

    <PaymentRefundSheet
      v-model:visible="showRefundSheet"
      v-model:refund-amount="refundForm.refundAmount"
      v-model:reason="refundForm.reason"
      :order="refundTargetOrder"
      :submitting="refundSubmitting"
      :amount-error="refundAmountError"
      :reason-error="refundReasonError"
      @fill-full="fillFullRefundAmount"
      @confirm="submitRefund"
    />

    <AppActionSheet
      :visible="channelSheetVisible"
      title="支付渠道"
      :items="channelSheetItems"
      @pick="onChannelPick"
      @cancel="channelSheetVisible = false"
    />
    <AppActionSheet
      :visible="statusSheetVisible"
      title="订单状态"
      :items="statusSheetItems"
      @pick="onStatusPick"
      @cancel="statusSheetVisible = false"
    />
  </view>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { onPullDownRefresh } from '@dcloudio/uni-app'
import ModuleDarkHero from '@/shared/ui/layout/ModuleDarkHero.vue'
import MonitorPanel from '@/shared/ui/layout/MonitorPanel.vue'
import SearchBar from '@/shared/ui/forms/SearchBar.vue'
import PermissionBlock from '@/shared/ui/feedback/PermissionBlock.vue'
import AppActionSheet from '@/shared/ui/feedback/AppActionSheet.vue'
import type { ActionSheetItem } from '@/shared/ui/feedback/stores/dialog'
import ListLoading from '@/shared/ui/lists/ListLoading.vue'
import ListFooter from '@/shared/ui/lists/ListFooter.vue'
import { useListPageShowRefresh } from '@/shared/ui/lists/useListPageShowRefresh'
import { useModulePermission } from '@/shared/session/permission/useModulePermission'
import PaymentDetailSheet from '../components/PaymentDetailSheet.vue'
import PaymentRecordsCard from '../components/PaymentRecordsCard.vue'
import PaymentRefundSheet from '../components/PaymentRefundSheet.vue'
import { usePaymentRecords } from '../composables/usePaymentRecords'

const { allowed, hasPerm } = useModulePermission('system:config:list')
const canEdit = computed(() => hasPerm('system:config:update'))

const channelOptions = [
  { label: '全部', value: '' },
  { label: '微信支付', value: 'wechat' },
  { label: '支付宝', value: 'alipay' },
]

const statusOptions = [
  { label: '全部', value: '' },
  { label: '待支付', value: 'PENDING' },
  { label: '已支付', value: 'PAID' },
  { label: '退款中', value: 'REFUNDING' },
  { label: '部分退款', value: 'PARTIAL_REFUNDED' },
  { label: '已退款', value: 'REFUNDED' },
]

const {
  paySyncingOrderNo,
  orderPageList,
  orderPageLoading,
  orderPageRefreshing,
  orderPageFinished,
  orderPageEmpty,
  orderPageTotal,
  orderSearch,
  showRefundSheet,
  refundTargetOrder,
  refundSubmitting,
  refundForm,
  refundAmountError,
  refundReasonError,
  showDetailSheet,
  detailOrder,
  detailRefunds,
  detailLoading,
  refundActionLoadingNo,
  refreshOrderPage,
  loadMoreOrderPage,
  resetOrderSearch,
  syncPayOrderAction,
  openRefundModal,
  fillFullRefundAmount,
  submitRefund,
  openOrderDetail,
  handleSyncRefund,
  handleRetryRefund,
} = usePaymentRecords()

function applySearch() {
  void refreshOrderPage()
}

const channelSheetVisible = ref(false)
const statusSheetVisible = ref(false)

const channelLabel = computed(() => {
  const found = channelOptions.find((item) => item.value === orderSearch.payType)
  return found ? found.label : '全部'
})

const statusLabel = computed(() => {
  const found = statusOptions.find((item) => item.value === orderSearch.status)
  return found ? found.label : '全部'
})

const channelSheetItems = computed<ActionSheetItem[]>(() =>
  channelOptions.map((item) => ({ label: item.label })),
)

const statusSheetItems = computed<ActionSheetItem[]>(() =>
  statusOptions.map((item) => ({ label: item.label })),
)

function onChannelPick(index: number) {
  channelSheetVisible.value = false
  const value = channelOptions[index]?.value ?? ''
  if (orderSearch.payType === value) return
  orderSearch.payType = value
  void refreshOrderPage()
}

function onStatusPick(index: number) {
  statusSheetVisible.value = false
  const value = statusOptions[index]?.value ?? ''
  if (orderSearch.status === value) return
  orderSearch.status = value
  void refreshOrderPage()
}

function onReset() {
  void resetOrderSearch()
}

useListPageShowRefresh(() => refreshOrderPage({ silent: true }), {
  loading: orderPageLoading,
  refreshing: orderPageRefreshing,
})

// 权限在冷启动/直链刷新时异步就绪，监听 allowed 变化后自动首屏加载
watch(
  allowed,
  (value) => {
    if (value) void refreshOrderPage()
  },
  { immediate: true },
)

onPullDownRefresh(async () => {
  if (allowed.value) {
    await refreshOrderPage()
  }
  uni.stopPullDownRefresh()
})
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;

.pay-records-page {
  padding-bottom: 0;
}

.filter-group {
  margin-top: 18rpx;
}

.filter-group__label {
  display: block;
  margin-bottom: 12rpx;
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;
  color: $color-text-secondary;
}

.filter-picker-select {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 64rpx;
  padding: 0 28rpx;
  border-radius: 32rpx;
  background: $color-bg-muted;
  border: 1px solid $color-border-light;
  box-sizing: border-box;
}

.filter-picker-select__text {
  font-size: $font-size-sm;
  color: $color-text-primary;
  font-weight: $font-weight-semibold;
}

.filter-picker-select__arrow {
  font-size: 24rpx;
  color: $color-text-secondary;
  margin-left: 12rpx;
}

.filter-actions {
  display: flex;
  justify-content: flex-end;
  gap: 12rpx;
  margin-top: 20rpx;
}

.filter-btn {
  margin: 0;
  height: 60rpx;
  line-height: 60rpx;
  padding: 0 28rpx;
  border-radius: $radius-full;
  background: $color-bg-muted;
  color: $color-text-regular;
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;

  &::after {
    border: none;
  }
}

.filter-btn--primary {
  background: linear-gradient(135deg, $color-primary 0%, #6366f1 100%);
  color: $color-text-inverse;
}

.pay-records-refresh {
  font-size: $font-size-sm;
  color: $color-primary;
}
</style>
