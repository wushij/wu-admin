<template>
  <view class="page-tab" :class="{ 'page-tab--bare': bare }">
    <slot />
    <CustomTabBar />
    <AiWuAssistant />
  </view>
</template>

<script setup lang="ts">
import CustomTabBar from '@/custom-tab-bar/index.vue'
import { AiWuAssistant } from '@/platform/assistant'

withDefaults(defineProps<{ bare?: boolean }>(), { bare: false })
</script>

<style lang="scss" scoped>
.page-tab--bare {
  padding-top: 0;
  padding-left: 16rpx;
  padding-right: 16rpx;
  background: transparent;
}
</style>
