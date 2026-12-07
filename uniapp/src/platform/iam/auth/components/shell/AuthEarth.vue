<template>

  <!-- #ifdef H5 -->

  <view class="auth-earth auth-earth--3d" :style="wrapStyle">

    <Earth3D

      v-if="earthReady"

      transparent

      :show-bars="true"

      :show-stars="true"

      :bar-count="barCount"

      :enable-orbit="enableOrbit"

      :enable-zoom="enableZoom"

      :segments="segments"

    />

    <!-- 地球加载占位：保持尺寸稳定，避免加载完成后布局跳动 -->

    <view v-else class="auth-earth__placeholder" aria-hidden="true"></view>

  </view>

  <!-- #endif -->

  <!-- #ifndef H5 -->

  <GlobeCanvas

    :size="size"

    color="#7ad4ff"

    glow-color="#38bdf8"

    :opacity="0.45"

    :speed="0.0018"

    vivid

  />

  <!-- #endif -->

</template>



<script setup lang="ts">

import { computed, onBeforeUnmount, onMounted, ref } from 'vue'

// #ifdef H5
import { defineAsyncComponent } from 'vue'

// three.js 体积较大，异步加载避免阻塞登录表单与验证码渲染
const Earth3D = defineAsyncComponent({
  loader: () => import('@/platform/iam/auth/components/earth/Earth3D/index.vue'),
  onError: (_error, _retry, fail) => fail(),
})

/**
 * 延迟挂载地球：首屏先让表单与验证码可用，
 * 空闲时再加载 three.js，避免与关键资源争抢带宽与主线程。
 */
const earthReady = ref(false)
let mountTimer: ReturnType<typeof setTimeout> | undefined

onMounted(() => {
  const ric = (window as unknown as {
    requestIdleCallback?: (cb: () => void, opts?: { timeout: number }) => number
  }).requestIdleCallback
  if (typeof ric === 'function') {
    ric(() => { earthReady.value = true }, { timeout: 1200 })
  } else {
    mountTimer = setTimeout(() => { earthReady.value = true }, 600)
  }
})

onBeforeUnmount(() => {
  if (mountTimer) clearTimeout(mountTimer)
})
// #endif

// #ifndef H5
// 小程序/App 不支持 defineAsyncComponent，须静态引入
import GlobeCanvas from '@/platform/iam/auth/components/earth/GlobeCanvas.vue'
// #endif



const props = withDefaults(

  defineProps<{

    size?: number

    barCount?: number

    enableOrbit?: boolean

    enableZoom?: boolean

    segments?: number

  }>(),

  {

    size: 190,

    barCount: 220,

    enableOrbit: true,

    enableZoom: false,

    segments: 96,

  },

)



const wrapStyle = computed(() => ({

  width: `${props.size}px`,

  height: `${props.size}px`,

}))

</script>



<style lang="scss" scoped>

.auth-earth--3d {

  margin: 0 auto;

  filter: drop-shadow(0 0 28px rgba(56, 189, 248, 0.28)) drop-shadow(0 0 48px rgba(99, 102, 241, 0.15));

}

/*
 * 地球加载占位：极淡同心光环，尺寸由父容器决定，
 * 保证 three.js 到位前后布局不跳动，也不出现视觉空白。
 */
.auth-earth__placeholder {

  width: 100%;

  height: 100%;

  border-radius: 50%;

  background:

    radial-gradient(circle at 50% 50%, rgba(56, 189, 248, 0.1) 0%, transparent 62%),

    radial-gradient(circle at 50% 50%, rgba(148, 163, 184, 0.05) 0%, transparent 72%);

  box-shadow:

    inset 0 0 0 1px rgba(125, 211, 252, 0.12),

    0 0 60px rgba(56, 189, 248, 0.08);

}

</style>


