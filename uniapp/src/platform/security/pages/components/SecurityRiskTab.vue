<template>
  <view>
    <MonitorPanel title="筛选条件">
      <SearchBar
        :model-value="keyword"
        placeholder="搜索用户名 / 昵称 / ID / IP"
        @update:model-value="$emit('update:keyword', $event)"
        @search="$emit('search')"
      />

      <view class="security-filter">
        <text class="security-filter__label">风险等级</text>
        <view class="security-chips">
          <text
            v-for="item in riskLevelOptions"
            :key="String(item.value)"
            class="security-chip"
            :class="{ 'security-chip--active': level === item.value }"
            @click="$emit('select-level', item.value)"
          >
            {{ item.label }}
          </text>
        </view>
      </view>

      <view class="security-filter">
        <text class="security-filter__label">封禁状态</text>
        <view class="security-chips">
          <text
            v-for="item in riskBlockedOptions"
            :key="String(item.value)"
            class="security-chip"
            :class="{ 'security-chip--active': blocked === item.value }"
            @click="$emit('select-blocked', item.value)"
          >
            {{ item.label }}
          </text>
        </view>
      </view>
    </MonitorPanel>

    <MonitorPanel title="风险主体明细">
      <template #extra>
        <view class="security-panel-extra">
          <text class="security-log-meta">{{ riskList.length }} 条已加载</text>
          <button v-if="canBlock" class="security-toolbar-btn" @click="$emit('open-block')">手动封禁</button>
        </view>
      </template>

      <ListCard v-for="item in riskList" :key="item.principal" class="security-risk">
        <view class="security-risk__head">
          <view class="security-risk__title">
            <DictTag
              :label="item.principalType === 'user' ? '账号' : 'IP'"
              :effect="item.principalType === 'user' ? 'primary' : 'default'"
            />
            <text class="security-risk__ip">{{ formatSubjectTitle(item) }}</text>
          </view>
          <DictTag
            :label="item.blocked ? `剩余 ${formatRemainingSeconds(item.remainingSeconds)}` : '正常'"
            :effect="item.blocked ? 'danger' : 'success'"
          />
        </view>

        <view class="security-risk__bar">
          <view class="security-risk__track">
            <view
              class="security-risk__fill"
              :class="{ 'security-risk__fill--danger': item.blocked || item.riskLevel >= 4 }"
              :style="{ width: `${Math.min(100, Math.round((item.riskScore / Math.max(1, banScore)) * 100))}%` }"
            />
          </view>
          <text class="security-risk__score">{{ item.riskScore }} 分 · {{ item.riskLevelText }}</text>
        </view>

        <view class="security-risk__meta">
          <text class="security-risk__meta-item">窗口内事件 {{ item.eventCount ?? 0 }} 次</text>
          <text class="security-risk__meta-item">最近触发 {{ item.lastEventTime || '—' }}</text>
        </view>

        <text v-if="item.ipaddr && item.principalType === 'user'" class="security-risk__meta-item">
          来源 IP：{{ item.ipaddr }}
        </text>
        <text v-if="item.reason" class="security-risk__reason">{{ item.reason }}</text>

        <view class="security-card__actions">
          <button class="outline-btn" @click="$emit('open-subject-events', item)">事件</button>
          <button
            v-if="item.blocked && canUnblock"
            class="outline-btn outline-btn--primary"
            @click="$emit('unblock', item)"
          >
            解封
          </button>
          <button
            v-else-if="canBlock"
            class="outline-btn outline-btn--danger"
            @click="$emit('open-block', item.principal)"
          >
            拉黑
          </button>
        </view>
      </ListCard>

      <EmptyState
        v-if="!riskLoading && !riskList.length"
        title="当前没有处于风险窗口中的主体"
        icon="shield-o"
      />
      <ListFooter v-else :loading="riskLoading" :finished="riskFinished" :empty="riskEmpty" />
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
import type { RiskSubjectVO } from '@/platform/security/types'
import {
  riskLevelOptions,
  riskBlockedOptions,
  formatSubjectTitle,
  formatRemainingSeconds,
} from '@/platform/security/pages/utils/display'

withDefaults(
  defineProps<{
    keyword: string
    level: number | undefined
    blocked: boolean | undefined
    canBlock: boolean
    canUnblock: boolean
    riskList: RiskSubjectVO[]
    riskLoading: boolean
    riskFinished: boolean
    riskEmpty: boolean
    banScore?: number
  }>(),
  { banScore: 120 },
)

defineEmits<{
  'update:keyword': [value: string]
  search: []
  'select-level': [value: number | undefined]
  'select-blocked': [value: boolean | undefined]
  'open-block': [principal?: string]
  'open-subject-events': [item: RiskSubjectVO]
  unblock: [item: RiskSubjectVO]
}>()
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;
@use '@/platform/security/pages/styles/security-tabs.scss' as *;

@include security-tab-shared-styles;

.security-card__actions {
  display: flex;
  justify-content: flex-end;
  gap: 12rpx;
  margin-top: 16rpx;
}

.security-risk {
  margin-top: 16rpx;
}

.security-risk__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12rpx;
}

.security-risk__ip {
  font-size: $font-size-base;
  font-weight: $font-weight-semibold;
  color: $color-text-primary;
  font-family: monospace;
}

.security-risk__bar {
  display: flex;
  align-items: center;
  gap: 16rpx;
  margin-top: 16rpx;
}

.security-risk__track {
  flex: 1;
  height: 12rpx;
  border-radius: 999rpx;
  background: $color-bg-muted;
  overflow: hidden;
}

.security-risk__fill {
  height: 100%;
  border-radius: 999rpx;
  background: linear-gradient(90deg, #f59e0b, #f97316);
}

.security-risk__fill--danger {
  background: linear-gradient(90deg, #ef4444, #dc2626);
}

.security-risk__score {
  flex-shrink: 0;
  font-size: $font-size-xs;
  color: $color-text-secondary;
}

.security-risk__reason {
  display: block;
  margin-top: 12rpx;
  font-size: $font-size-sm;
  color: $color-text-regular;
  line-height: 1.5;
}

.security-risk__title {
  display: flex;
  align-items: center;
  gap: 10rpx;
  min-width: 0;
}

.security-risk__meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8rpx 24rpx;
  margin-top: 12rpx;
}

.security-risk__meta-item {
  display: block;
  margin-top: 4rpx;
  font-size: $font-size-xs;
  color: $color-text-secondary;
}
</style>
