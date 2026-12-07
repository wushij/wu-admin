<template>
  <view class="quota-card">
    <view class="quota-card__head">
      <view class="quota-card__title-wrap">
        <view class="quota-dot" :class="`quota-dot--${quotaStatusLevel}`" />
        <text class="quota-card__title">Tavily 官方实时额度看板</text>
        <StatusTag v-if="usage?.currentPlan" :label="usage.currentPlan" effect="primary" />
      </view>
      <text
        class="quota-card__refresh"
        :class="{ 'is-disabled': !canEdit || loading }"
        @tap="canEdit && !loading && emit('refresh')"
      >
        {{ loading ? '刷新中' : '刷新用量' }}
      </text>
    </view>

    <view v-if="usage && usage.valid" class="quota-card__body">
      <view class="quota-stats">
        <view class="quota-stat">
          <text class="quota-stat__label">当月剩余可用</text>
          <view class="quota-stat__val-row">
            <text class="quota-stat__val quota-stat__val--green">{{ planRemaining }}</text>
            <text class="quota-stat__unit">次</text>
          </view>
          <text class="quota-stat__hint">次月自动重置</text>
        </view>
        <view class="quota-stat">
          <text class="quota-stat__label">当月已消耗</text>
          <view class="quota-stat__val-row">
            <text class="quota-stat__val">{{ usage.usage ?? 0 }}</text>
            <text class="quota-stat__unit">次</text>
          </view>
          <text class="quota-stat__hint">
            {{ (usage.limit ?? 0) > 0 ? `总额度 ${usage.limit} 次/月` : '按量计费/动态配额' }}
          </text>
        </view>
      </view>

      <view class="quota-sub">
        <text class="quota-sub__item">Search: {{ usage.searchUsage ?? 0 }}</text>
        <text class="quota-sub__item">Extract: {{ usage.extractUsage ?? 0 }}</text>
        <text class="quota-sub__item">
          Crawl/Research: {{ (usage.crawlUsage ?? 0) + (usage.researchUsage ?? 0) }}
        </text>
      </view>

      <view class="quota-progress">
        <view class="quota-progress__meta">
          <text>额度消耗占比 {{ planUsagePercent }}%</text>
          <text v-if="(usage.paygoLimit ?? 0) > 0">
            按量：{{ usage.paygoUsage ?? 0 }} / {{ usage.paygoLimit }}
          </text>
        </view>
        <view class="quota-progress__track">
          <view
            class="quota-progress__fill"
            :style="{ width: `${planUsagePercent}%`, backgroundColor: progressColor }"
          />
        </view>
      </view>

      <text class="quota-card__tip">官方用量统计约有 15~30 分钟延迟</text>
    </view>

    <view v-else class="quota-card__empty">
      <text class="quota-card__empty-text">
        {{ usage?.message || '配置 API Key 后点击「测试连通与查额度」即可查看官方实时用量' }}
      </text>
    </view>
  </view>
</template>

<script setup lang="ts">
import StatusTag from '@/shared/ui/primitives/StatusTag.vue'
import type { TavilyUsageVO } from '../../types'

defineProps<{
  usage: TavilyUsageVO | null
  loading: boolean
  canEdit: boolean
  planRemaining: number
  planUsagePercent: number
  quotaStatusLevel: 'idle' | 'error' | 'warning' | 'success'
  progressColor: string
}>()

const emit = defineEmits<{ refresh: [] }>()
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;

.quota-card {
  margin: 20rpx 24rpx 24rpx;
  padding: 22rpx;
  border-radius: $radius-lg;
  background: $color-bg-muted;
  border: 1rpx solid $color-border-light;
}

.quota-card__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12rpx;
  margin-bottom: 16rpx;
}

.quota-card__title-wrap {
  display: flex;
  align-items: center;
  gap: 10rpx;
  flex: 1;
  min-width: 0;
  flex-wrap: wrap;
}

.quota-dot {
  width: 14rpx;
  height: 14rpx;
  border-radius: 50%;
  flex-shrink: 0;
}

.quota-dot--idle {
  background: #9ca3af;
}

.quota-dot--success {
  background: #10b981;
}

.quota-dot--warning {
  background: #f59e0b;
}

.quota-dot--error {
  background: #ef4444;
}

.quota-card__title {
  font-size: $font-size-sm;
  font-weight: $font-weight-semibold;
  color: $color-text-primary;
}

.quota-card__refresh {
  font-size: $font-size-xs;
  color: $color-primary;
  font-weight: 500;
  flex-shrink: 0;
}

.quota-card__refresh.is-disabled {
  opacity: 0.45;
}

.quota-stats {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 14rpx;
  margin-bottom: 16rpx;
}

.quota-stat {
  padding: 16rpx;
  border-radius: $radius-md;
  background: $color-bg-card;
  border: 1rpx solid $color-border-light;
}

.quota-stat__label {
  display: block;
  font-size: 22rpx;
  color: $color-text-secondary;
}

.quota-stat__val-row {
  display: flex;
  align-items: baseline;
  gap: 6rpx;
  margin-top: 6rpx;
}

.quota-stat__val {
  font-size: 34rpx;
  font-weight: $font-weight-bold;
  color: $color-text-primary;
}

.quota-stat__val--green {
  color: #059669;
}

.quota-stat__unit {
  font-size: 22rpx;
  color: $color-text-secondary;
}

.quota-stat__hint {
  display: block;
  margin-top: 4rpx;
  font-size: 20rpx;
  color: $color-text-placeholder;
}

.quota-sub {
  display: flex;
  flex-wrap: wrap;
  gap: 10rpx 20rpx;
  padding: 12rpx 16rpx;
  border-radius: $radius-md;
  background: $color-bg-card;
  margin-bottom: 14rpx;
}

.quota-sub__item {
  font-size: 22rpx;
  color: $color-text-secondary;
}

.quota-progress__meta {
  display: flex;
  justify-content: space-between;
  font-size: 22rpx;
  color: $color-text-secondary;
  margin-bottom: 8rpx;
}

.quota-progress__track {
  height: 12rpx;
  border-radius: $radius-full;
  background: $color-border-light;
  overflow: hidden;
}

.quota-progress__fill {
  height: 100%;
  border-radius: $radius-full;
  transition: width 0.25s ease;
}

.quota-card__tip {
  display: block;
  margin-top: 12rpx;
  font-size: 20rpx;
  color: $color-text-placeholder;
}

.quota-card__empty {
  padding: 20rpx 12rpx;
  text-align: center;
}

.quota-card__empty-text {
  font-size: $font-size-xs;
  color: $color-text-secondary;
  line-height: 1.5;
}
</style>
