<template>
  <view v-if="visible" class="text-preview" @touchmove.stop.prevent>
    <view class="text-preview__mask" @click="close" />
    <view class="text-preview__panel">
      <!-- 顶部拖拽指示胶囊 -->
      <view class="text-preview__handle-wrap">
        <view class="text-preview__handle" />
      </view>

      <!-- 头部信息区 -->
      <view class="text-preview__header">
        <view class="text-preview__badge" :class="`text-preview__badge--${badgeTheme}`">
          <text class="text-preview__badge-text">{{ extTag }}</text>
        </view>
        <view class="text-preview__heading">
          <text class="text-preview__title">{{ fileName || '文本预览' }}</text>
          <view class="text-preview__meta">
            <text class="text-preview__pill text-preview__pill--accent">
              {{ isMd ? 'Markdown 文档' : `${extTag} 文本` }}
            </text>
            <text v-if="fileSize != null" class="text-preview__pill">
              {{ formatBytes(fileSize) }}
            </text>
            <text v-if="content" class="text-preview__pill">
              {{ charCountLabel }}
            </text>
            <text v-if="truncated" class="text-preview__pill text-preview__pill--warn">
              已截取前 20,000 字
            </text>
          </view>
        </view>
        <view class="text-preview__close" aria-label="关闭" @click="close">
          <!-- #ifdef H5 -->
          <svg viewBox="0 0 24 24" class="text-preview__close-svg" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round">
            <line x1="18" y1="6" x2="6" y2="18" />
            <line x1="6" y1="6" x2="18" y2="18" />
          </svg>
          <!-- #endif -->
          <!-- #ifndef H5 -->
          <text class="text-preview__close-char">×</text>
          <!-- #endif -->
        </view>
      </view>

      <!-- Markdown 视图切换胶囊 -->
      <view v-if="isMd && content && !loading" class="text-preview__toolbar">
        <view class="text-preview__switch">
          <view
            class="text-preview__switch-item"
            :class="{ 'is-active': viewMode === 'rendered' }"
            @click="viewMode = 'rendered'"
          >
            <text>渲染视图</text>
          </view>
          <view
            class="text-preview__switch-item"
            :class="{ 'is-active': viewMode === 'source' }"
            @click="viewMode = 'source'"
          >
            <text>原文源码</text>
          </view>
        </view>
      </view>

      <!-- 正文阅读卡片（长圆边框容器） -->
      <scroll-view scroll-y class="text-preview__scroll">
        <view class="text-preview__card">
          <view v-if="loading" class="text-preview__skeleton">
            <view class="text-preview__skeleton-bar is-title" />
            <view class="text-preview__skeleton-bar" />
            <view class="text-preview__skeleton-bar is-short" />
            <view class="text-preview__skeleton-bar" />
            <view class="text-preview__skeleton-bar is-mid" />
          </view>

          <view v-else-if="!content" class="text-preview__state">
            <text>空文件，暂无可展示内容</text>
          </view>

          <!-- Markdown 渲染视图 -->
          <template v-else-if="isMd && viewMode === 'rendered'">
            <!-- #ifdef H5 -->
            <div
              class="markdown-body text-preview__md"
              v-html="renderedMarkdownHtml"
              @click="onMarkdownClick"
            />
            <!-- #endif -->
            <!-- #ifndef H5 -->
            <text class="text-preview__plain">{{ fallbackMarkdownText }}</text>
            <!-- #endif -->
          </template>

          <!-- 源码 / 普通文本 / 美化 JSON -->
          <text v-else class="text-preview__source">{{ formattedSource }}</text>
        </view>
      </scroll-view>

      <!-- 底部长圆胶囊操作按钮 -->
      <view class="text-preview__footer">
        <button
          class="text-preview__btn text-preview__btn--ghost"
          :disabled="!content"
          @click="copyContent"
        >
          复制内容
        </button>
        <button class="text-preview__btn" @click="close">关闭</button>
      </view>
    </view>
  </view>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { fileSuffix, isMarkdown } from '@/shared/support/file-type'
import { renderMarkdown } from '@/shared/markdown/chat-markdown'
import { cleanMarkdownText, formatBytes } from '@/shared/utils/format'
import { openLightbox } from '@/shared/ui/feedback/composables/lightbox'

const props = defineProps<{
  visible: boolean
  fileName?: string
  fileSize?: number
  content?: string
  loading?: boolean
  truncated?: boolean
}>()

const emit = defineEmits<{
  close: []
}>()

const viewMode = ref<'rendered' | 'source'>('rendered')

watch(
  () => [props.visible, props.fileName],
  () => {
    viewMode.value = 'rendered'
  },
)

const ext = computed(() => fileSuffix({ originalName: props.fileName || '' }))
const isMd = computed(() => isMarkdown({ originalName: props.fileName || '' }))
const isJson = computed(() => ext.value === '.json')

const extTag = computed(() => {
  const raw = ext.value.replace('.', '').toUpperCase()
  if (!raw) return 'TXT'
  if (raw === 'MARKDOWN') return 'MD'
  return raw.slice(0, 4)
})

const badgeTheme = computed(() => {
  if (isMd.value) return 'md'
  if (isJson.value) return 'json'
  if (['.ts', '.js', '.vue', '.html', '.css', '.xml', '.yml', '.yaml'].includes(ext.value)) return 'code'
  return 'txt'
})

const charCountLabel = computed(() => {
  const len = props.content?.length || 0
  return `${len.toLocaleString()} 字`
})

const renderedMarkdownHtml = computed(() => {
  if (!isMd.value || !props.content) return ''
  return renderMarkdown(props.content)
})

const fallbackMarkdownText = computed(() => {
  if (!props.content) return ''
  return cleanMarkdownText(props.content)
})

const formattedSource = computed(() => {
  const raw = props.content || ''
  if (isJson.value && raw) {
    try {
      return JSON.stringify(JSON.parse(raw), null, 2)
    } catch {
      return raw
    }
  }
  return raw
})

/** H5 端点击 Markdown 渲染结果中的图片，弹出灯箱大图预览 */
function onMarkdownClick(event: Event) {
  // #ifdef H5
  const target = event.target as HTMLElement | null
  if (!target || target.tagName !== 'IMG') return
  const imgEl = target as HTMLImageElement
  const currentSrc = imgEl.currentSrc || imgEl.getAttribute('src') || ''
  if (!currentSrc) return

  event.preventDefault()
  event.stopPropagation()

  const container = event.currentTarget as HTMLElement | null
  const allImgs = container ? Array.from(container.querySelectorAll('img')) : []
  const urls = allImgs
    .map((el) => el.currentSrc || el.getAttribute('src') || '')
    .filter(Boolean)

  openLightbox({
    urls: urls.length > 0 ? urls : [currentSrc],
    current: currentSrc,
  })
  // #endif
}

function close() {
  emit('close')
}

function copyContent() {
  if (!props.content) return
  uni.setClipboardData({
    data: props.content,
    success: () => uni.showToast({ title: '已复制', icon: 'success' }),
  })
}
</script>

<style lang="scss" scoped>
.text-preview {
  position: fixed;
  inset: 0;
  z-index: 1000;
  display: flex;
  align-items: flex-end;
  justify-content: center;
}

.text-preview__mask {
  position: absolute;
  inset: 0;
  background: rgba(15, 23, 42, 0.48);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
}

.text-preview__panel {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  width: 100%;
  max-width: 720px;
  max-height: 86vh;
  margin: 0 auto;
  padding: 0 $page-padding-x calc($page-padding-y + env(safe-area-inset-bottom));
  box-sizing: border-box;
  background: linear-gradient(180deg, #ffffff 0%, #f7f9fd 100%);
  border-top: 2rpx solid rgba(255, 255, 255, 0.9);
  border-radius: 44rpx 44rpx 0 0;
  box-shadow: 0 -16rpx 48rpx rgba(15, 23, 42, 0.14);
  animation: text-preview-in 0.26s $ease-out;
}

.text-preview__handle-wrap {
  display: flex;
  justify-content: center;
  padding: 16rpx 0 8rpx;
}

.text-preview__handle {
  width: 76rpx;
  height: 8rpx;
  border-radius: $radius-full;
  background: rgba(148, 163, 184, 0.45);
}

.text-preview__header {
  display: flex;
  align-items: center;
  gap: 18rpx;
  padding: 12rpx 0 20rpx;
}

.text-preview__badge {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  min-width: 76rpx;
  height: 76rpx;
  padding: 0 14rpx;
  border-radius: 26rpx;
  box-sizing: border-box;
  box-shadow: 0 6rpx 16rpx rgba(79, 70, 229, 0.14);

  &--md {
    background: linear-gradient(135deg, #4f46e5 0%, #7c3aed 100%);
    color: #ffffff;
  }

  &--json {
    background: linear-gradient(135deg, #0284c7 0%, #06b6d4 100%);
    color: #ffffff;
  }

  &--code {
    background: linear-gradient(135deg, #1e293b 0%, #334155 100%);
    color: #e2e8f0;
  }

  &--txt {
    background: linear-gradient(135deg, #64748b 0%, #94a3b8 100%);
    color: #ffffff;
  }
}

.text-preview__badge-text {
  font-size: 22rpx;
  font-weight: $font-weight-bold;
  letter-spacing: 1rpx;
}

.text-preview__heading {
  flex: 1;
  min-width: 0;
}

.text-preview__title {
  display: block;
  overflow: hidden;
  font-size: $font-size-lg;
  font-weight: $font-weight-bold;
  color: $color-text-primary;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.text-preview__meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10rpx;
  margin-top: 8rpx;
}

.text-preview__pill {
  display: inline-flex;
  align-items: center;
  height: 36rpx;
  padding: 0 16rpx;
  border-radius: $radius-full;
  background: rgba(100, 116, 139, 0.1);
  color: $color-text-secondary;
  font-size: 20rpx;
  font-weight: $font-weight-semibold;
  line-height: 1;

  &--accent {
    background: rgba(79, 70, 229, 0.1);
    color: #4f46e5;
  }

  &--warn {
    background: rgba(245, 158, 11, 0.14);
    color: #b45309;
  }
}

.text-preview__close {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 64rpx;
  height: 64rpx;
  border-radius: $radius-full;
  background: rgba(148, 163, 184, 0.14);
  border: 1.5rpx solid rgba(148, 163, 184, 0.18);
  color: $color-text-secondary;
  transition: transform $duration-fast $ease-out, background-color $duration-fast ease;

  &:active {
    transform: scale(0.92);
    background: rgba(148, 163, 184, 0.24);
  }
}

.text-preview__close-svg {
  width: 30rpx;
  height: 30rpx;
}

.text-preview__close-char {
  font-size: 38rpx;
  line-height: 1;
}

/* 视图模式长圆胶囊切换条 */
.text-preview__toolbar {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  margin-bottom: 16rpx;
}

.text-preview__switch {
  display: inline-flex;
  align-items: center;
  padding: 6rpx;
  border-radius: $radius-full;
  background: rgba(226, 232, 240, 0.7);
  border: 1.5rpx solid rgba(148, 163, 184, 0.16);
}

.text-preview__switch-item {
  padding: 10rpx 26rpx;
  border-radius: $radius-full;
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;
  color: $color-text-secondary;
  transition: all $duration-fast $ease-out;

  &.is-active {
    background: #ffffff;
    color: #4f46e5;
    box-shadow: 0 4rpx 12rpx rgba(15, 23, 42, 0.08);
  }
}

.text-preview__scroll {
  flex: 1;
  min-height: 0;
  max-height: 56vh;
}

/* 长圆边框内容卡片 */
.text-preview__card {
  padding: 28rpx 30rpx;
  border-radius: 36rpx;
  background: #ffffff;
  border: 2rpx solid rgba(99, 102, 241, 0.14);
  box-shadow: 0 8rpx 28rpx rgba(79, 70, 229, 0.05);
  box-sizing: border-box;
}

.text-preview__md {
  font-size: 27rpx;
  line-height: 1.75;
  color: $color-text-primary;

  :deep(img) {
    cursor: zoom-in;
    border-radius: 24rpx;
    box-shadow: 0 6rpx 20rpx rgba(15, 23, 42, 0.08);
  }
}

.text-preview__plain {
  display: block;
  font-size: 27rpx;
  line-height: 1.75;
  color: $color-text-primary;
  white-space: pre-wrap;
  word-break: break-word;
}

.text-preview__source {
  display: block;
  font-family: Consolas, 'Courier New', ui-monospace, monospace;
  font-size: 24rpx;
  line-height: 1.75;
  color: $color-text-primary;
  white-space: pre-wrap;
  word-break: break-word;
}

.text-preview__state {
  padding: 72rpx 0;
  text-align: center;
  font-size: $font-size-sm;
  color: $color-text-secondary;
}

/* 骨架屏占位 */
.text-preview__skeleton {
  display: flex;
  flex-direction: column;
  gap: 18rpx;
  padding: 8rpx 0;
}

.text-preview__skeleton-bar {
  height: 26rpx;
  width: 100%;
  border-radius: $radius-full;
  background: linear-gradient(90deg, #eef2f7 25%, #e2e8f0 50%, #eef2f7 75%);
  background-size: 200% 100%;
  animation: text-preview-shimmer 1.4s infinite linear;

  &.is-title {
    width: 62%;
    height: 34rpx;
    margin-bottom: 8rpx;
  }

  &.is-mid {
    width: 78%;
  }

  &.is-short {
    width: 48%;
  }
}

.text-preview__footer {
  display: flex;
  gap: 20rpx;
  padding-top: 24rpx;
}

/* 长圆胶囊底部操作按钮 */
.text-preview__btn {
  flex: 1;
  height: 88rpx;
  line-height: 88rpx;
  border: none;
  border-radius: $radius-full;
  background: linear-gradient(135deg, #4f46e5 0%, #6366f1 100%);
  box-shadow: 0 10rpx 24rpx rgba(79, 70, 229, 0.24);
  color: $color-text-inverse;
  font-size: $font-size-md;
  font-weight: $font-weight-semibold;
  transition: transform $duration-fast $ease-out, opacity $duration-fast ease;

  &::after {
    border: none;
  }

  &:active {
    transform: scale(0.97);
    opacity: 0.92;
  }

  &--ghost {
    background: rgba(79, 70, 229, 0.06);
    border: 2rpx solid rgba(79, 70, 229, 0.22);
    box-shadow: none;
    color: #4f46e5;
    line-height: 84rpx;

    &:active {
      background: rgba(79, 70, 229, 0.12);
    }
  }

  &[disabled] {
    opacity: 0.45;
    box-shadow: none;
  }
}

@keyframes text-preview-in {
  from {
    opacity: 0;
    transform: translateY(100%);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@keyframes text-preview-shimmer {
  0% {
    background-position: 200% 0;
  }
  100% {
    background-position: -200% 0;
  }
}
</style>
