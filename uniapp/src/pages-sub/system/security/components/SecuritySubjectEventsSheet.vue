<template>
  <AppBottomSheet
    :visible="visible"
    title="最近安全事件"
    :snap-points="[64, 90]"
    @update:visible="emit('update:visible', $event)"
  >
    <view v-if="subject" class="subject-summary">
      <DictTag
        :label="subject.principalType === 'user' ? '账号' : 'IP'"
        :effect="subject.principalType === 'user' ? 'primary' : 'default'"
      />
      <text class="subject-summary__title">{{ formatSubjectTitle(subject) }}</text>
      <text class="subject-summary__score">{{ subject.riskScore }} 分 · {{ subject.riskLevelText }}</text>
    </view>

    <view v-for="item in events" :key="item.id" class="subject-event">
      <view class="subject-event__head">
        <DictTag :label="formatEventTypeName(item.eventType)" :effect="eventTypeTone(item.eventType)" />
        <text class="subject-event__delta">+{{ item.riskDelta }}</text>
      </view>
      <text class="subject-event__reason">{{ item.reason || '—' }}</text>
      <view class="subject-event__meta">
        <text class="subject-event__time">{{ formatDateTime(item.createTime, true) }}</text>
        <text class="subject-event__time">累计 {{ item.totalRiskScore }} 分</text>
      </view>
    </view>

    <text v-if="loading" class="subject-loading">加载中…</text>
    <EmptyState
      v-if="!loading && !events.length"
      title="该主体最近没有安全事件"
      icon="shield-o"
    />

    <template #footer>
      <button class="sheet-close-btn" @click="emit('update:visible', false)">关闭</button>
    </template>
  </AppBottomSheet>
</template>

<script setup lang="ts">
import AppBottomSheet from '@/components/base/AppBottomSheet/index.vue'
import DictTag from '@/components/base/DictTag/index.vue'
import EmptyState from '@/components/base/EmptyState/index.vue'
import { formatDateTime } from '@/utils/display/format'
import type { RiskSubjectVO, SecurityEventVO } from '@/api/system/security'

defineProps<{
  visible: boolean
  loading: boolean
  subject: RiskSubjectVO | null
  events: SecurityEventVO[]
  formatSubjectTitle: (item: RiskSubjectVO) => string
  formatEventTypeName: (type: string) => string
  eventTypeTone: (type: string) => 'warning' | 'danger' | 'primary' | 'default'
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
}>()
</script>

<style lang="scss" scoped>
.subject-summary {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12rpx;
  padding: 18rpx 20rpx;
  margin-bottom: 16rpx;
  border-radius: $radius-md;
  background: $color-bg-muted;
}

.subject-summary__title {
  flex: 1;
  min-width: 0;
  font-size: $font-size-base;
  font-weight: $font-weight-semibold;
  color: $color-text-primary;
  word-break: break-all;
}

.subject-summary__score {
  font-size: $font-size-xs;
  color: $color-text-secondary;
  font-weight: $font-weight-semibold;
}

.subject-event {
  padding: 20rpx 0;
  border-bottom: 1px solid $color-border-light;
}

.subject-event:last-of-type {
  border-bottom: none;
}

.subject-event__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12rpx;
}

.subject-event__delta {
  font-size: $font-size-sm;
  font-weight: $font-weight-bold;
  color: $color-danger;
}

.subject-event__reason {
  display: block;
  margin-top: 10rpx;
  font-size: $font-size-sm;
  color: $color-text-primary;
  line-height: 1.5;
}

.subject-event__meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12rpx;
  margin-top: 8rpx;
}

.subject-event__time {
  font-size: $font-size-xs;
  color: $color-text-secondary;
}

.subject-loading {
  display: block;
  padding: 36rpx 0;
  text-align: center;
  font-size: $font-size-sm;
  color: $color-text-secondary;
}

.sheet-close-btn {
  width: 100%;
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
