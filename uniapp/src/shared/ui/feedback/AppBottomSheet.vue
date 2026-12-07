<template>
  <view v-if="visible" class="bottom-sheet-root">
    <view class="bottom-sheet__mask" @tap.stop="onMaskTap" @touchmove.stop.prevent />
    <view
      class="bottom-sheet__panel"
      :class="{ 'is-dragging': dragging }"
      :style="panelStyle"
      role="dialog"
      aria-modal="true"
      @tap.stop
    >
      <!-- 顶部胶囊拖拽手柄区 -->
      <view
        class="bottom-sheet__handle-area"
        @touchstart="onDragStart"
        @touchmove.stop.prevent="onDragMove"
        @touchend="onDragEnd"
        @touchcancel="onDragEnd"
      >
        <view class="bottom-sheet__handle" />
      </view>

      <!-- 标题栏（同样支持下拉切换档位） -->
      <view
        v-if="title || showClose"
        class="bottom-sheet__header"
        @touchstart="onDragStart"
        @touchmove.stop.prevent="onDragMove"
        @touchend="onDragEnd"
        @touchcancel="onDragEnd"
      >
        <text class="bottom-sheet__title">{{ title }}</text>
        <view class="bottom-sheet__header-actions">
          <view v-if="snapList.length > 1" class="bottom-sheet__snap-btn" @tap.stop="cycleSnap">
            <text>{{ isFullSnap ? '收起' : '展开' }}</text>
          </view>
          <view v-if="showClose" class="bottom-sheet__close" aria-label="关闭" @tap.stop="close">
            <svg viewBox="0 0 24 24" class="bottom-sheet__close-svg" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
              <line x1="18" y1="6" x2="6" y2="18" />
              <line x1="6" y1="6" x2="18" y2="18" />
            </svg>
          </view>
        </view>
      </view>

      <!-- 内容区：仅当内部 scrollTop <= 2 且向下拖动时接管拖拽，防止手势冲突 -->
      <scroll-view
        scroll-y
        class="bottom-sheet__scroll"
        @scroll="onInnerScroll"
        @touchstart="onBodyTouchStart"
        @touchmove="onBodyTouchMove"
        @touchend="onBodyTouchEnd"
        @touchcancel="onBodyTouchEnd"
      >
        <view class="bottom-sheet__body">
          <slot />
        </view>
      </scroll-view>

      <view v-if="$slots.footer" class="bottom-sheet__footer">
        <slot name="footer" />
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from 'vue'

const props = withDefaults(
  defineProps<{
    visible: boolean
    title?: string
    /** 吸附档位高度（百分比 vh），默认支持 Half(62) 与 Full(90) */
    snapPoints?: number[]
    /** 初始档位索引 */
    initialSnap?: number
    maskClosable?: boolean
    showClose?: boolean
  }>(),
  {
    snapPoints: () => [62, 90],
    initialSnap: 0,
    maskClosable: true,
    showClose: true,
  },
)

const emit = defineEmits<{
  'update:visible': [value: boolean]
  close: []
}>()

const snapList = computed(() => {
  const sorted = [...props.snapPoints].filter((n) => n > 10 && n <= 96).sort((a, b) => a - b)
  return sorted.length ? sorted : [62, 90]
})

const currentSnapIndex = ref(0)
const dragOffsetPx = ref(0)
const dragging = ref(false)

let startY = 0
let bodyDragMode: 'idle' | 'sheet' | 'scroll' = 'idle'
let innerScrollTop = 0
let savedScrollY = 0

function getTouchY(e: TouchEvent | { touches?: Array<{ clientY: number }>; changedTouches?: Array<{ clientY: number }> }): number {
  const touch = e.touches?.[0] || e.changedTouches?.[0]
  return touch ? touch.clientY : 0
}

function getViewportHeight(): number {
  if (typeof window !== 'undefined' && window.innerHeight) {
    return window.innerHeight
  }
  return uni.getSystemInfoSync().windowHeight || 720
}

const activeVh = computed(() => {
  const list = snapList.value
  const idx = Math.min(Math.max(currentSnapIndex.value, 0), list.length - 1)
  return list[idx]
})

const isFullSnap = computed(() => currentSnapIndex.value >= snapList.value.length - 1)

const panelStyle = computed(() => ({
  height: `${activeVh.value}vh`,
  transform: `translate3d(0, ${Math.max(0, dragOffsetPx.value)}px, 0)`,
}))

function close() {
  emit('update:visible', false)
  emit('close')
}

function onMaskTap() {
  if (!props.maskClosable) return
  close()
}

function cycleSnap() {
  if (snapList.value.length <= 1) return
  currentSnapIndex.value = isFullSnap.value ? 0 : snapList.value.length - 1
}

function onDragStart(e: TouchEvent) {
  dragging.value = true
  startY = getTouchY(e)
  dragOffsetPx.value = 0
}

function onDragMove(e: TouchEvent) {
  if (!dragging.value) return
  const dy = getTouchY(e) - startY
  if (dy > 0) {
    dragOffsetPx.value = dy
  } else if (currentSnapIndex.value < snapList.value.length - 1) {
    // 向上拉预览阻尼，松手切换更高档位
    dragOffsetPx.value = Math.max(-40, dy * 0.25)
  }
}

function settleDrag(dy: number) {
  const vhPx = getViewportHeight()
  const closeThreshold = Math.min(140, vhPx * 0.18)

  if (dy < -45 && currentSnapIndex.value < snapList.value.length - 1) {
    currentSnapIndex.value += 1
  } else if (dy > closeThreshold) {
    if (currentSnapIndex.value > 0) {
      currentSnapIndex.value -= 1
    } else {
      close()
    }
  }
  dragging.value = false
  dragOffsetPx.value = 0
}

function onDragEnd(e: TouchEvent) {
  if (!dragging.value) return
  const dy = getTouchY(e) - startY
  settleDrag(dy)
}

function onInnerScroll(e: { detail?: { scrollTop?: number } }) {
  innerScrollTop = e.detail?.scrollTop ?? 0
}

function onBodyTouchStart(e: TouchEvent) {
  startY = getTouchY(e)
  bodyDragMode = 'idle'
}

function onBodyTouchMove(e: TouchEvent) {
  const dy = getTouchY(e) - startY
  if (bodyDragMode === 'idle') {
    if (innerScrollTop <= 2 && dy > 6) {
      bodyDragMode = 'sheet'
      dragging.value = true
    } else {
      bodyDragMode = 'scroll'
    }
  }
  if (bodyDragMode === 'sheet') {
    if (e.cancelable) e.preventDefault()
    dragOffsetPx.value = Math.max(0, dy)
  }
}

function onBodyTouchEnd(e: TouchEvent) {
  if (bodyDragMode === 'sheet') {
    settleDrag(getTouchY(e) - startY)
  }
  bodyDragMode = 'idle'
}

function lockH5Scroll(lock: boolean) {
  // #ifdef H5
  if (typeof document === 'undefined') return
  if (lock) {
    savedScrollY = window.scrollY || document.documentElement.scrollTop || 0
    document.body.style.overflow = 'hidden'
    document.body.style.position = 'fixed'
    document.body.style.top = `-${savedScrollY}px`
    document.body.style.width = '100%'
  } else {
    document.body.style.overflow = ''
    document.body.style.position = ''
    document.body.style.top = ''
    document.body.style.width = ''
    window.scrollTo(0, savedScrollY)
  }
  // #endif
}

watch(
  () => props.visible,
  (visible) => {
    if (visible) {
      const idx = Math.min(Math.max(props.initialSnap, 0), snapList.value.length - 1)
      currentSnapIndex.value = idx
      dragOffsetPx.value = 0
      dragging.value = false
      innerScrollTop = 0
      lockH5Scroll(true)
    } else {
      lockH5Scroll(false)
    }
  },
)

onUnmounted(() => {
  if (props.visible) {
    lockH5Scroll(false)
  }
})
</script>

<style lang="scss" scoped>
.bottom-sheet-root {
  position: fixed;
  inset: 0;
  z-index: 1600;
  display: flex;
  align-items: flex-end;
  justify-content: center;
}

.bottom-sheet__mask {
  position: absolute;
  inset: 0;
  background: rgba(15, 23, 42, 0.46);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
  animation: sheet-mask-in $duration-normal ease;
}

.bottom-sheet__panel {
  position: relative;
  z-index: 1;
  width: 100%;
  max-width: 960rpx;
  display: flex;
  flex-direction: column;
  border-radius: 36rpx 36rpx 0 0;
  background: $color-bg-card;
  box-shadow: 0 -16rpx 48rpx rgba(15, 23, 42, 0.16);
  overflow: hidden;
  transition: height $duration-normal $ease-out, transform $duration-normal $ease-out;
  animation: bottom-sheet-in $duration-normal $ease-out;

  &.is-dragging {
    transition: none;
  }
}

.bottom-sheet__handle-area {
  flex-shrink: 0;
  display: flex;
  justify-content: center;
  padding: 18rpx 0 10rpx;
}

.bottom-sheet__handle {
  width: 72rpx;
  height: 8rpx;
  border-radius: $radius-full;
  background: $color-border;
}

.bottom-sheet__header {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  padding: 6rpx 32rpx 20rpx;
  border-bottom: 1px solid $color-border-light;
}

.bottom-sheet__title {
  flex: 1;
  min-width: 0;
  font-size: $font-size-lg;
  font-weight: $font-weight-bold;
  color: $color-text-primary;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.bottom-sheet__header-actions {
  display: flex;
  align-items: center;
  gap: 12rpx;
  flex-shrink: 0;
}

.bottom-sheet__snap-btn {
  height: 52rpx;
  line-height: 52rpx;
  padding: 0 20rpx;
  border-radius: $radius-full;
  background: $color-bg-muted;
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;
  color: $color-text-secondary;

  &:active {
    opacity: 0.8;
  }
}

.bottom-sheet__close {
  width: 56rpx;
  height: 56rpx;
  border-radius: 50%;
  background: $color-bg-muted;
  color: $color-text-secondary;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: transform $duration-fast $ease-out, background-color $duration-fast ease;

  &:active {
    transform: scale(0.92);
    background: $color-border-light;
  }
}

.bottom-sheet__close-svg {
  width: 28rpx;
  height: 28rpx;
}

.bottom-sheet__scroll {
  flex: 1;
  min-height: 0;
  width: 100%;
  overscroll-behavior: contain;
}

.bottom-sheet__body {
  padding: 24rpx 32rpx calc(24rpx + env(safe-area-inset-bottom));
}

.bottom-sheet__footer {
  flex-shrink: 0;
  padding: 16rpx 32rpx calc(16rpx + env(safe-area-inset-bottom));
  background: $color-bg-card;
  border-top: 1px solid $color-border-light;
}

@keyframes sheet-mask-in {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}

@keyframes bottom-sheet-in {
  from {
    opacity: 0;
    transform: translate3d(0, 100%, 0);
  }
  to {
    opacity: 1;
    transform: translate3d(0, 0, 0);
  }
}
</style>
