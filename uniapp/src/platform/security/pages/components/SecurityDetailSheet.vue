<template>
  <AppBottomSheet
    :visible="visible"
    title="安全拦截详情"
    :snap-points="[62, 88]"
    @update:visible="emit('update:visible', $event)"
  >
    <template v-if="event">
      <view class="detail-row">
        <text class="detail-label">事件类型</text>
        <DictTag :label="formatEventTypeName(event.eventType)" :effect="eventTypeTone(event.eventType)" />
      </view>
      <view class="detail-row">
        <text class="detail-label">风险主体</text>
        <text class="detail-value">{{ principalText(event) }}</text>
      </view>
      <view class="detail-row">
        <text class="detail-label">客户端 IP</text>
        <text class="detail-value">{{ event.ipaddr }}</text>
      </view>
      <view class="detail-row">
        <text class="detail-label">处置动作</text>
        <DictTag :label="formatAction(event.action)" :effect="actionTone(event.action)" />
      </view>
      <view class="detail-row">
        <text class="detail-label">请求端点</text>
        <text class="detail-value">{{ event.requestMethod }} {{ event.requestUri }}</text>
      </view>
      <view class="detail-row">
        <text class="detail-label">风险分值</text>
        <text class="detail-value">本次 +{{ event.riskDelta }}，当前 {{ event.totalRiskScore }} 分</text>
      </view>
      <view class="detail-row">
        <text class="detail-label">拦截时间</text>
        <text class="detail-value">{{ formatDateTime(event.createTime, true) }}</text>
      </view>

      <text class="detail-block-label">触发原因</text>
      <text class="detail-reason">{{ event.reason || '—' }}</text>

      <text class="detail-block-label">User-Agent</text>
      <view class="detail-ua">
        <text>{{ event.userAgent || '无 User-Agent 头' }}</text>
      </view>
    </template>

    <template #footer>
      <view class="sheet-actions">
        <button v-if="canBlock" class="sheet-btn sheet-btn--danger" @click="emit('block')">
          拉黑主体
        </button>
        <button v-if="canDelete" class="sheet-btn" @click="emit('delete')">
          删除
        </button>
        <button class="sheet-btn" @click="emit('update:visible', false)">
          关闭
        </button>
      </view>
    </template>
  </AppBottomSheet>
</template>

<script setup lang="ts">
import AppBottomSheet from '@/shared/ui/feedback/AppBottomSheet.vue'
import { DictTag } from '@/platform/iam'
import { formatDateTime } from '@/shared/utils/format'
import type { SecurityEventVO } from '@/platform/security/types'
import { formatAction, actionTone } from '@/platform/security/pages/utils/display'

defineProps<{
  visible: boolean
  event: SecurityEventVO | null
  canBlock: boolean
  canDelete: boolean
  formatEventTypeName: (type: string) => string
  eventTypeTone: (type: string) => 'warning' | 'danger' | 'primary' | 'default'
}>()

const emit = defineEmits<{
  'update:visible': [value: boolean]
  block: []
  delete: []
}>()

/** 账号主体优先展示后端回填的用户名，缺失时回退到 user:{id} 原始标识 */
function principalText(event: SecurityEventVO | null): string {
  if (!event) return '—'
  const account = (event.username || event.nickname || '').trim()
  if (event.principal?.startsWith('user:') && account) {
    return `${account}（${event.principal}）`
  }
  return event.principal || event.ipaddr || '—'
}
</script>

<style lang="scss" scoped>
.detail-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20rpx;
  padding: 16rpx 0;
  border-bottom: 1px solid $color-border-light;
}

.detail-label {
  flex-shrink: 0;
  font-size: $font-size-sm;
  color: $color-text-secondary;
}

.detail-block-label {
  display: block;
  margin-top: 24rpx;
  font-size: $font-size-sm;
  color: $color-text-secondary;
}

.detail-value {
  flex: 1;
  text-align: right;
  font-size: $font-size-sm;
  color: $color-text-primary;
  word-break: break-all;
}

.detail-reason {
  display: block;
  margin-top: 10rpx;
  font-size: $font-size-sm;
  color: $color-danger;
  line-height: 1.5;
}

.detail-ua {
  margin-top: 10rpx;
  padding: 16rpx 20rpx;
  border-radius: $radius-md;
  background: $color-bg-muted;
  font-size: 22rpx;
  color: $color-text-secondary;
  line-height: 1.5;
  word-break: break-all;
}

.sheet-actions {
  display: flex;
  gap: 16rpx;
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
