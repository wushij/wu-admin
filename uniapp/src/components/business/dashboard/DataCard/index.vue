<template>
  <view class="data-card" @click="emit('click')">
    <ModuleIcon :icon="icon" :theme="theme" size="md" />
    <view class="data-card__body">
      <CountUpText class="data-card__value" :value="value" />
      <text class="data-card__title">{{ title }}</text>
      <text v-if="footer" class="data-card__footer">{{ footer }}</text>
    </view>
  </view>
</template>

<script setup lang="ts">
import ModuleIcon from '@/components/base/ModuleIcon/index.vue'
import CountUpText from '@/components/base/CountUpText/index.vue'
import type { IconName } from '@/constants/iconfont'

defineProps<{
  title: string
  value: string | number
  icon: IconName
  theme: string
  footer?: string
}>()

const emit = defineEmits<{ click: [] }>()
</script>

<style lang="scss" scoped>

.data-card {
  display: flex;
  align-items: center;
  gap: 20rpx;
  padding: 24rpx;
  border-radius: $radius-lg;
  background: $color-bg-card;
  border: 1px solid $color-border-light;
  box-shadow: $shadow-card;
  transition: transform $duration-fast $ease-out, box-shadow $duration-fast $ease-out;
}

/* #ifdef H5 */
@media (hover: hover) and (pointer: fine) {
  .data-card:hover {
    transform: translateY(-4rpx);
    box-shadow: $shadow-hover-lift;
  }
}
/* #endif */

.data-card:active {
  transform: scale(0.97);
}

.data-card__body {
  flex: 1;
  min-width: 0;
}

.data-card__value {
  display: block;
  font-size: $font-size-xl;
  font-weight: $font-weight-bold;
  color: $color-text-primary;
  line-height: 1.2;
}

.data-card__title {
  display: block;
  margin-top: 4rpx;
  font-size: $font-size-xs;
  color: $color-text-secondary;
}

.data-card__footer {
  display: block;
  margin-top: 8rpx;
  font-size: 20rpx;
  color: $color-text-placeholder;
}
</style>
