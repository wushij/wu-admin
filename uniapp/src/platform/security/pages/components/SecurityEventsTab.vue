<template>
  <view>
    <MonitorPanel title="筛选条件">
      <SearchBar
        :model-value="ipaddr"
        placeholder="搜索 IP / 用户名 / user:ID"
        @update:model-value="$emit('update:ipaddr', $event)"
        @search="$emit('search')"
      />

      <view class="security-filter">
        <text class="security-filter__label">事件类型</text>
        <view class="security-chips security-chips--row">
          <text
            v-for="item in primaryEventTypeOptions"
            :key="item.value"
            class="security-chip"
            :class="{ 'security-chip--active': eventType === item.value }"
            @click="$emit('select-type', item.value)"
          >
            {{ item.label }}
          </text>
          <text
            class="security-chip security-chip--more"
            :class="{ 'security-chip--active': isExtraActive }"
            @click="$emit('pick-extra-type')"
          >
            {{ moreLabel }}
          </text>
        </view>
      </view>
    </MonitorPanel>

    <MonitorPanel title="拦截事件明细">
      <template #extra>
        <view class="security-panel-extra">
          <text class="security-log-meta">{{ list.length }} 条已加载</text>
          <button
            v-if="canClear"
            class="security-toolbar-btn security-toolbar-btn--danger"
            @click="$emit('clear')"
          >
            清空
          </button>
        </view>
      </template>

      <ListCard v-for="item in list" :key="item.id" class="security-card" @click="$emit('open-detail', item)">
        <view class="security-card__head">
          <view class="security-card__tags">
            <DictTag :label="formatEventTypeName(item.eventType)" :effect="eventTypeTone(item.eventType)" />
            <DictTag :label="formatAction(item.action)" :effect="actionTone(item.action)" />
          </view>
          <text class="security-card__score">+{{ item.riskDelta }}</text>
        </view>

        <view class="security-card__row">
          <text class="security-card__ip">{{ formatEventSubject(item) }}</text>
          <text class="security-card__time">{{ formatDateTime(item.createTime, true) }}</text>
        </view>

        <text class="security-card__reason">{{ item.reason || '—' }}</text>
        <text class="security-card__endpoint">{{ item.requestMethod }} {{ item.requestUri }}</text>
        <text class="security-card__total">当前风险分 {{ item.totalRiskScore }} 分</text>
      </ListCard>

      <EmptyState v-if="empty" title="暂无安全拦截事件" icon="shield-o" />
      <ListFooter v-else :loading="loading" :finished="finished" :empty="empty" />
    </MonitorPanel>
  </view>
</template>

<script setup lang="ts">
import MonitorPanel from '@/shared/ui/layout/MonitorPanel.vue'
import SearchBar from '@/shared/ui/forms/SearchBar.vue'
import ListFooter from '@/shared/ui/lists/ListFooter.vue'
import ListCard from '@/shared/ui/lists/ListCard.vue'
import { DictTag } from '@/platform/iam'
import EmptyState from '@/shared/ui/primitives/EmptyState.vue'
import { formatDateTime } from '@/shared/utils/format'
import type { SecurityEventVO } from '@/platform/security/types'
import {
  primaryEventTypeOptions,
  formatEventTypeName,
  eventTypeTone,
  formatAction,
  actionTone,
} from '@/platform/security/pages/utils/display'

defineProps<{
  ipaddr: string
  eventType: string
  isExtraActive: boolean
  moreLabel: string
  canClear: boolean
  list: SecurityEventVO[]
  loading: boolean
  finished: boolean
  empty: boolean
}>()

defineEmits<{
  'update:ipaddr': [value: string]
  search: []
  'select-type': [value: string]
  'pick-extra-type': []
  clear: []
  'open-detail': [item: SecurityEventVO]
}>()
function formatEventSubject(item: SecurityEventVO): string {
  const account = (item.username || item.nickname || '').trim()
  if (item.principal?.startsWith('user:') && account) {
    return item.ipaddr ? `${account} · ${item.ipaddr}` : `${account}（${item.principal}）`
  }
  return item.ipaddr || item.principal || '—'
}
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;
@use '@/platform/security/pages/styles/security-tabs.scss' as *;

@include security-tab-shared-styles;

.security-card {
  margin-top: 16rpx;
}

.security-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12rpx;
}

.security-card__tags {
  display: flex;
  align-items: center;
  gap: 10rpx;
  flex-wrap: wrap;
}

.security-card__score {
  flex-shrink: 0;
  font-size: $font-size-sm;
  font-weight: $font-weight-bold;
  color: $color-danger;
}

.security-card__row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12rpx;
  margin-top: 12rpx;
}

.security-card__ip {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: $font-size-base;
  font-weight: $font-weight-semibold;
  color: $color-text-primary;
}

.security-card__time {
  flex-shrink: 0;
  font-size: $font-size-xs;
  color: $color-text-secondary;
}

.security-card__reason {
  display: block;
  margin-top: 10rpx;
  font-size: $font-size-sm;
  color: $color-text-regular;
  line-height: 1.5;
}

.security-card__endpoint {
  display: block;
  margin-top: 8rpx;
  font-size: $font-size-xs;
  color: $color-text-secondary;
  word-break: break-all;
}

.security-card__total {
  display: block;
  margin-top: 6rpx;
  font-size: $font-size-xs;
  color: $color-text-placeholder;
}
</style>
