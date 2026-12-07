<template>
  <view
    v-if="lightboxState.visible"
    class="app-lightbox"
    role="dialog"
    aria-modal="true"
    @touchmove.stop.prevent
  >
    <view class="app-lightbox__topbar">
      <view class="app-lightbox__counter">
        <text>{{ lightboxState.index + 1 }} / {{ lightboxState.urls.length }}</text>
      </view>
      <view class="app-lightbox__actions">
        <view class="app-lightbox__icon-btn" aria-label="缩放" @tap.stop="toggleZoom">
          <text class="app-lightbox__zoom-label">{{ zoomed ? '1×' : '2×' }}</text>
        </view>
        <view class="app-lightbox__icon-btn" aria-label="关闭" @tap.stop="closeLightbox">
          <svg viewBox="0 0 24 24" class="app-lightbox__svg" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
            <line x1="18" y1="6" x2="6" y2="18" />
            <line x1="6" y1="6" x2="18" y2="18" />
          </svg>
        </view>
      </view>
    </view>

    <swiper
      class="app-lightbox__swiper"
      :current="lightboxState.index"
      :duration="240"
      @change="onSwiperChange"
    >
      <swiper-item
        v-for="(url, i) in lightboxState.urls"
        :key="`${url}-${i}`"
        class="app-lightbox__slide"
        @tap="onSlideTap"
      >
        <view
          class="app-lightbox__img-box"
          :class="{ 'is-zoomed': zoomed && i === lightboxState.index }"
        >
          <image
            class="app-lightbox__img"
            :src="url"
            mode="aspectFit"
          />
        </view>
      </swiper-item>
    </swiper>
  </view>
</template>

<script setup lang="ts">
import { onUnmounted, ref, watch } from 'vue'
import { closeLightbox, lightboxState, setLightboxIndex } from '@/shared/ui/feedback/stores/lightbox'

const zoomed = ref(false)
let lastTapAt = 0
let savedScrollY = 0

function toggleZoom() {
  zoomed.value = !zoomed.value
}

function onSwiperChange(e: { detail?: { current?: number } }) {
  zoomed.value = false
  if (typeof e.detail?.current === 'number') {
    setLightboxIndex(e.detail.current)
  }
}

function onSlideTap() {
  const now = Date.now()
  if (now - lastTapAt < 260) {
    lastTapAt = 0
    toggleZoom()
    return
  }
  lastTapAt = now
  setTimeout(() => {
    if (lastTapAt === now) {
      closeLightbox()
    }
  }, 270)
}

function onKeydown(e: KeyboardEvent) {
  if (!lightboxState.visible) return
  if (e.key === 'Escape') {
    closeLightbox()
  } else if (e.key === 'ArrowLeft') {
    zoomed.value = false
    setLightboxIndex(lightboxState.index - 1)
  } else if (e.key === 'ArrowRight') {
    zoomed.value = false
    setLightboxIndex(lightboxState.index + 1)
  }
}

function toggleLock(lock: boolean) {
  // #ifdef H5
  if (typeof document === 'undefined' || typeof window === 'undefined') return
  if (lock) {
    savedScrollY = window.scrollY || document.documentElement.scrollTop || 0
    document.body.style.overflow = 'hidden'
    window.addEventListener('keydown', onKeydown)
  } else {
    document.body.style.overflow = ''
    window.removeEventListener('keydown', onKeydown)
    window.scrollTo(0, savedScrollY)
  }
  // #endif
}

watch(
  () => lightboxState.visible,
  (visible) => {
    zoomed.value = false
    toggleLock(visible)
  },
)

onUnmounted(() => {
  if (lightboxState.visible) {
    toggleLock(false)
  }
})
</script>

<style lang="scss" scoped>
.app-lightbox {
  position: fixed;
  inset: 0;
  z-index: 2400;
  background: rgba(2, 6, 23, 0.94);
  backdrop-filter: blur(10px);
  -webkit-backdrop-filter: blur(10px);
  display: flex;
  flex-direction: column;
  animation: lightbox-in $duration-fast $ease-out;
}

.app-lightbox__topbar {
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  z-index: 2;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: calc(24rpx + env(safe-area-inset-top)) 28rpx 16rpx;
}

.app-lightbox__counter {
  padding: 10rpx 24rpx;
  border-radius: $radius-full;
  background: rgba(255, 255, 255, 0.14);
  border: 1px solid rgba(255, 255, 255, 0.16);
  color: #f8fafc;
  font-size: $font-size-sm;
  font-weight: $font-weight-semibold;
  font-variant-numeric: tabular-nums;
}

.app-lightbox__actions {
  display: flex;
  align-items: center;
  gap: 16rpx;
}

.app-lightbox__icon-btn {
  width: 68rpx;
  height: 68rpx;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.14);
  border: 1px solid rgba(255, 255, 255, 0.18);
  color: #f8fafc;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: transform $duration-fast $ease-out, background-color $duration-fast ease;

  &:active {
    transform: scale(0.92);
    background: rgba(255, 255, 255, 0.24);
  }
}

.app-lightbox__zoom-label {
  font-size: $font-size-xs;
  font-weight: $font-weight-bold;
  color: #f8fafc;
}

.app-lightbox__svg {
  width: 32rpx;
  height: 32rpx;
}

.app-lightbox__swiper {
  flex: 1;
  width: 100%;
  height: 100%;
}

.app-lightbox__slide {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.app-lightbox__img-box {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 120rpx 24rpx calc(48rpx + env(safe-area-inset-bottom));
  box-sizing: border-box;
  transition: transform $duration-normal $ease-out;

  &.is-zoomed {
    transform: scale(1.85);
  }
}

.app-lightbox__img {
  width: 100%;
  height: 100%;
}

@keyframes lightbox-in {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}
</style>
