<template>
  <view
    class="aimodel-card"
    :class="{
      'is-disabled': item.status === 0,
      'is-default': item.isDefault === 1,
    }"
  >
    <!-- 头部：品牌图标 + 名称/供应商类型标签 + 右上角状态圆点 -->
    <view class="aimodel-card__head">
      <view class="aimodel-card__badge" :style="badgeStyle">
        <AiProviderIcon :provider="item.provider" :size="24" />
      </view>

      <view class="aimodel-card__title-wrap">
        <view class="aimodel-card__name-row">
          <text class="aimodel-card__title">{{ item.name }}</text>
          <view v-if="item.isDefault === 1" class="default-badge">
            <image :src="STAR_ICON_URI" class="default-badge__star" mode="aspectFit" />
            <text>默认</text>
          </view>
        </view>
        <view class="aimodel-card__sub-row">
          <text class="aimodel-card__provider">{{ providerLabel }}</text>
          <view class="type-pill" :class="isEmbedding ? 'is-embed' : 'is-chat'">
            <text>{{ isEmbedding ? '向量模型' : '对话模型' }}</text>
          </view>
        </view>
      </view>

      <view class="status-pill" :class="item.status === 1 ? 'is-active' : 'is-inactive'">
        <view class="status-pill__dot" />
        <text>{{ item.status === 1 ? '已启用' : '已停用' }}</text>
      </view>
    </view>

    <!-- 参数区：完整展示模型标识，避免标题栏长名截断 -->
    <view class="aimodel-card__body">
      <view class="info-row">
        <text class="info-label">模型标识</text>
        <text class="info-val info-val--code">{{ item.modelName || '—' }}</text>
      </view>
      <view class="info-row">
        <text class="info-label">接口地址</text>
        <text class="info-val ellipsis">{{ item.baseUrl || '—' }}</text>
      </view>
      <view class="info-row">
        <text class="info-label">API Key</text>
        <view class="info-val">
          <text class="key-pill" :class="{ 'is-configured': item.hasApiKey }">
            {{ item.hasApiKey ? (item.apiKeyMasked || '已配置') : '未配置' }}
          </text>
        </view>
      </view>
      <view class="info-row">
        <text class="info-label">{{ isEmbedding ? '向量参数' : '模型参数' }}</text>
        <text v-if="isEmbedding" class="info-val">
          维度 {{ item.dimension ?? '未配置' }} · 批量 {{ item.batchSize ?? 16 }}
        </text>
        <text v-else class="info-val">
          温度 {{ item.temperature ?? 0.7 }} · {{ item.maxTokens ?? 8192 }} Tokens
        </text>
      </view>

      <view
        v-if="testLatency !== undefined"
        class="test-badge"
        :class="testLatency >= 0 ? 'is-ok' : 'is-fail'"
      >
        <text>{{ testLatency >= 0 ? `连接正常 · ${testLatency}ms` : '连接失败，请检查配置' }}</text>
      </view>
    </view>

    <!-- 底部操作栏：主次分明，避免同级色块堆砌 -->
    <view class="aimodel-card__foot">
      <view class="foot-actions">
        <view class="op-btn op-btn--outline" @click.stop="emit('test', item)">
          <text>测试</text>
        </view>
        <view
          v-if="item.isDefault !== 1 && item.status === 1"
          class="op-btn op-btn--warn"
          @click.stop="emit('default', item)"
        >
          <text>设为默认</text>
        </view>
        <view class="op-btn op-btn--primary" @click.stop="emit('edit', item.id)">
          <text>编辑</text>
        </view>
        <view
          v-if="item.isDefault !== 1"
          class="op-btn op-btn--text-danger"
          @click.stop="emit('delete', item)"
        >
          <text>删除</text>
        </view>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import AiProviderIcon from '@/platform/assistant/model/components/AiProviderIcon.vue'
import { providerMeta } from '@/platform/assistant/model/constants/aiProviders'
import type { AiModelVO } from '@/platform/assistant/model/types'

const props = defineProps<{
  item: AiModelVO
  testLatency?: number
}>()

const emit = defineEmits<{
  test: [item: AiModelVO]
  default: [item: AiModelVO]
  edit: [id: number]
  delete: [item: AiModelVO]
}>()

const STAR_ICON_URI =
  "data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 24 24' fill='%23ffffff'><path d='M12 2l3.09 6.26L22 9.27l-5 4.87 1.18 6.88L12 17.77l-6.18 3.25L7 14.14 2 9.27l6.91-1.01L12 2z'/></svg>"

const meta = computed(() => providerMeta(props.item.provider))
const providerLabel = computed(() => meta.value.label)
const badgeStyle = computed(() => ({
  background: meta.value.bg,
  color: meta.value.color,
}))
const isEmbedding = computed(() => props.item.modelType === 'embedding')
</script>

<style lang="scss" scoped>
.aimodel-card {
  display: flex;
  flex-direction: column;
  gap: 20rpx;
  padding: 26rpx 26rpx 22rpx;
  margin-bottom: $card-gap;
  border-radius: $radius-lg;
  background: $color-bg-card;
  border: 1rpx solid $color-border-light;
  box-shadow: $shadow-card;
  transition: opacity $duration-fast ease;

  &.is-default {
    border-color: rgba(79, 70, 229, 0.28);
    box-shadow: 0 6rpx 24rpx rgba(79, 70, 229, 0.08);
  }

  &.is-disabled {
    opacity: 0.68;
  }
}

.aimodel-card__head {
  display: flex;
  align-items: center;
  gap: 18rpx;
}

.aimodel-card__badge {
  flex-shrink: 0;
  width: 76rpx;
  height: 76rpx;
  border-radius: 20rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 1rpx solid rgba(15, 23, 42, 0.05);
}

.aimodel-card__title-wrap {
  flex: 1;
  min-width: 0;
}

.aimodel-card__name-row {
  display: flex;
  align-items: center;
  gap: 10rpx;
  min-width: 0;
}

.aimodel-card__title {
  flex: 1;
  min-width: 0;
  font-size: $font-size-md;
  font-weight: $font-weight-bold;
  color: $color-text-primary;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.default-badge {
  display: inline-flex;
  align-items: center;
  gap: 6rpx;
  padding: 4rpx 12rpx;
  border-radius: $radius-full;
  background: linear-gradient(135deg, #f59e0b 0%, #d97706 100%);
  flex-shrink: 0;

  text {
    font-size: 20rpx;
    color: #ffffff;
    font-weight: $font-weight-semibold;
    line-height: 1;
  }
}

.default-badge__star {
  width: 20rpx;
  height: 20rpx;
  flex-shrink: 0;
}

.aimodel-card__sub-row {
  display: flex;
  align-items: center;
  gap: 10rpx;
  margin-top: 8rpx;
}

.aimodel-card__provider {
  font-size: $font-size-xs;
  color: $color-text-secondary;
  font-weight: 500;
}

.type-pill {
  padding: 2rpx 14rpx;
  border-radius: $radius-full;

  text {
    font-size: 20rpx;
    font-weight: $font-weight-semibold;
  }

  &.is-chat {
    background: $color-primary-muted;

    text {
      color: $color-primary;
    }
  }

  &.is-embed {
    background: $color-success-bg;

    text {
      color: #059669;
    }
  }
}

.status-pill {
  display: inline-flex;
  align-items: center;
  gap: 8rpx;
  padding: 6rpx 16rpx;
  border-radius: $radius-full;
  flex-shrink: 0;

  text {
    font-size: $font-size-xs;
    font-weight: $font-weight-semibold;
  }

  &.is-active {
    background: $color-success-bg;

    text {
      color: #059669;
    }

    .status-pill__dot {
      background: #10b981;
    }
  }

  &.is-inactive {
    background: $color-info-bg;

    text {
      color: $color-text-secondary;
    }

    .status-pill__dot {
      background: #94a3b8;
    }
  }
}

.status-pill__dot {
  width: 12rpx;
  height: 12rpx;
  border-radius: 50%;
}

.aimodel-card__body {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
  padding: 18rpx 20rpx;
  border-radius: $radius-md;
  background: $color-bg-muted;
  border: 1rpx solid $color-border-light;
}

.info-row {
  display: flex;
  align-items: center;
  gap: 16rpx;
  font-size: $font-size-xs;

  .info-label {
    flex-shrink: 0;
    width: 108rpx;
    color: $color-text-secondary;
  }

  .info-val {
    flex: 1;
    min-width: 0;
    color: $color-text-primary;
    font-size: 23rpx;

    &.ellipsis {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
  }

  .info-val--code {
    font-weight: 500;
    word-break: break-all;
  }
}

.key-pill {
  display: inline-block;
  padding: 2rpx 14rpx;
  border-radius: $radius-full;
  font-size: 21rpx;
  font-family: monospace;
  background: $color-info-bg;
  color: $color-text-secondary;

  &.is-configured {
    background: $color-success-bg;
    color: #059669;
    font-weight: $font-weight-semibold;
  }
}

.test-badge {
  display: inline-flex;
  align-items: center;
  padding: 6rpx 16rpx;
  border-radius: $radius-sm;
  font-size: 22rpx;
  font-weight: 500;
  margin-top: 2rpx;

  &.is-ok {
    background: $color-success-bg;
    color: #059669;
  }

  &.is-fail {
    background: $color-danger-bg;
    color: #dc2626;
  }
}

.aimodel-card__foot {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  padding-top: 16rpx;
  border-top: 1rpx solid $color-border-light;
}

.foot-actions {
  display: flex;
  align-items: center;
  gap: 12rpx;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.op-btn {
  padding: 10rpx 22rpx;
  border-radius: $radius-full;
  transition: transform $duration-fast $ease-out, opacity $duration-fast ease;

  &:active {
    transform: scale(0.95);
    opacity: 0.85;
  }

  text {
    font-size: 23rpx;
    font-weight: $font-weight-semibold;
    line-height: 1.2;
  }

  &--outline {
    background: $color-bg-card;
    border: 1rpx solid $color-border;

    text {
      color: $color-text-regular;
    }
  }

  &--warn {
    background: $color-warning-bg;

    text {
      color: #d97706;
    }
  }

  &--primary {
    background: $color-primary-muted;

    text {
      color: $color-primary;
    }
  }

  &--text-danger {
    padding: 10rpx 14rpx;
    background: transparent;

    text {
      color: $color-danger;
      font-weight: 500;
    }
  }
}
</style>
