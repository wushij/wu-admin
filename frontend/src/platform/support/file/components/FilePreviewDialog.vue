<template>
  <el-dialog
    :model-value="visible"
    title="文件预览"
    :width="dialogWidth"
    destroy-on-close
    @update:model-value="$emit('update:visible', $event)"
    @closed="$emit('closed')"
  >
    <div class="preview-container">
      <div v-if="loading" class="preview-loading">
        <el-icon class="is-loading" :size="32"><Loading /></el-icon>
        <span>加载中…</span>
      </div>
      <img
        v-if="isImage"
        :src="blobUrl"
        class="preview-media"
        alt="预览"
        @load="$emit('media-loaded')"
      />
      <video
        v-else-if="isVideo"
        :src="blobUrl"
        class="preview-media"
        controls
        preload="metadata"
        playsinline
        @loadeddata="$emit('media-loaded')"
        @error="$emit('media-error')"
      />
      <audio
        v-else-if="isAudio"
        :src="blobUrl"
        controls
        preload="metadata"
        style="width: 100%"
        @loadeddata="$emit('media-loaded')"
        @error="$emit('media-error')"
      />
      <iframe v-else-if="isPdf" :src="blobUrl" class="preview-iframe" />
      <div
        v-else-if="isText && showMarkdown"
        class="preview-markdown"
        v-html="markdownHtml"
      />
      <div v-else-if="isText" class="preview-text-wrap">
        <pre class="preview-text">{{ text }}</pre>
      </div>
      <iframe
        v-else-if="isOffice"
        :src="officeUrl"
        class="preview-iframe"
        frameborder="0"
        allowfullscreen
      />
      <div v-else class="preview-other">
        <FileTypeIcon
          :file-name="file?.originalName"
          :file-type="file?.fileSuffix || file?.fileType"
          size="lg"
        />
        <p>{{ file?.originalName }}</p>
        <p class="preview-tip">该文件类型暂不支持预览</p>
        <el-button v-if="file" type="primary" @click="$emit('download', file)">下载文件</el-button>
      </div>
    </div>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { Loading } from '@element-plus/icons-vue'
import MarkdownIt from 'markdown-it'
import FileTypeIcon from '@/shared/ui/icons/FileTypeIcon.vue'
import type { FileRecord } from '@/platform/support/file/api'
import { isMarkdown } from '../utils/fileTypeHelpers'

const props = defineProps<{
  visible: boolean
  dialogWidth: string
  file: FileRecord | null
  blobUrl: string
  text: string
  loading: boolean
  isImage: boolean
  isVideo: boolean
  isAudio: boolean
  isPdf: boolean
  isText: boolean
  isOffice: boolean
  officeUrl: string
}>()

/** 关闭原始 HTML，防止上传的 Markdown 注入脚本；链接统一新窗口打开 */
const markdown = new MarkdownIt({ html: false, linkify: true, breaks: true })
const defaultLinkOpen = markdown.renderer.rules.link_open
  ?? ((tokens, idx, options, _env, self) => self.renderToken(tokens, idx, options))
markdown.renderer.rules.link_open = (tokens, idx, options, env, self) => {
  tokens[idx].attrSet('target', '_blank')
  tokens[idx].attrSet('rel', 'noopener noreferrer')
  return defaultLinkOpen(tokens, idx, options, env, self)
}

/** 超过 200KB 的文档退回纯文本，避免大文件渲染阻塞弹窗 */
const showMarkdown = computed(
  () => isMarkdown(props.file) && !!props.text && props.text.length <= 200_000,
)
const markdownHtml = computed(() => (showMarkdown.value ? markdown.render(props.text) : ''))

defineEmits<{
  'update:visible': [value: boolean]
  closed: []
  'media-loaded': []
  'media-error': []
  download: [file: FileRecord]
}>()
</script>

<style scoped>
.preview-container {
  display: flex;
  justify-content: center;
  align-items: center;
  min-height: 300px;
  width: 100%;
}

.preview-loading {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  min-height: 200px;
  color: var(--el-text-color-secondary);
}

.preview-media {
  max-width: 100%;
  max-height: 70vh;
  display: block;
  margin: 0 auto;
}

.preview-iframe {
  width: 100%;
  height: 75vh;
  border: none;
}

.preview-markdown {
  width: 100%;
  max-height: 70vh;
  overflow: auto;
  padding: 16px 24px;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  color: var(--el-text-color-primary);
  font-size: 14px;
  line-height: 1.75;
  word-break: break-word;
}

.preview-markdown :deep(h1),
.preview-markdown :deep(h2),
.preview-markdown :deep(h3),
.preview-markdown :deep(h4),
.preview-markdown :deep(h5),
.preview-markdown :deep(h6) {
  margin: 20px 0 12px;
  color: var(--el-text-color-primary);
  font-weight: 600;
  line-height: 1.4;
}

.preview-markdown :deep(h1) {
  padding-bottom: 8px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  font-size: 24px;
}

.preview-markdown :deep(h2) {
  padding-bottom: 6px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  font-size: 20px;
}

.preview-markdown :deep(h3) {
  font-size: 17px;
}

.preview-markdown :deep(h4) {
  font-size: 15px;
}

.preview-markdown :deep(p) {
  margin: 0 0 12px;
}

.preview-markdown :deep(ul),
.preview-markdown :deep(ol) {
  margin: 0 0 12px;
  padding-left: 24px;
}

.preview-markdown :deep(li) {
  margin: 4px 0;
}

.preview-markdown :deep(a) {
  color: var(--el-color-primary);
  text-decoration: none;
}

.preview-markdown :deep(a:hover) {
  text-decoration: underline;
}

.preview-markdown :deep(code) {
  padding: 2px 5px;
  border-radius: 4px;
  background: var(--el-fill-color-light);
  color: var(--el-text-color-primary);
  font-family: Consolas, Monaco, monospace;
  font-size: 13px;
}

.preview-markdown :deep(pre) {
  margin: 0 0 12px;
  padding: 12px;
  overflow: auto;
  border-radius: 6px;
  background: var(--el-fill-color-light);
}

.preview-markdown :deep(pre code) {
  padding: 0;
  background: transparent;
  font-size: 13px;
  line-height: 1.6;
}

.preview-markdown :deep(blockquote) {
  margin: 0 0 12px;
  padding: 8px 12px;
  border-left: 3px solid var(--el-color-primary-light-5);
  background: var(--el-fill-color-lighter);
  color: var(--el-text-color-secondary);
}

.preview-markdown :deep(blockquote p:last-child) {
  margin-bottom: 0;
}

.preview-markdown :deep(table) {
  display: block;
  width: max-content;
  max-width: 100%;
  margin: 0 0 12px;
  overflow: auto;
  border-collapse: collapse;
}

.preview-markdown :deep(th),
.preview-markdown :deep(td) {
  padding: 6px 10px;
  border: 1px solid var(--el-border-color-lighter);
  text-align: left;
}

.preview-markdown :deep(th) {
  background: var(--el-fill-color-light);
  font-weight: 600;
}

.preview-markdown :deep(hr) {
  margin: 20px 0;
  border: none;
  border-top: 1px solid var(--el-border-color-lighter);
}

.preview-markdown :deep(img) {
  max-width: 100%;
  height: auto;
}

.preview-text-wrap {
  width: 100%;
  max-height: 70vh;
  overflow: auto;
  background: #1e1e1e;
  border-radius: 4px;
  padding: 12px;
}

.preview-text {
  margin: 0;
  color: #d4d4d4;
  font-size: 13px;
  white-space: pre-wrap;
  font-family: Consolas, Monaco, monospace;
}

.preview-other {
  text-align: center;
  padding: 24px;
}

.preview-other p {
  margin: 8px 0;
}

.preview-tip {
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
</style>
