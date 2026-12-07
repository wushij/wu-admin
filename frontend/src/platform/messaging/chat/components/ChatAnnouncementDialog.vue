<template>
  <el-dialog
    :model-value="modelValue"
    title="群公告"
    width="520px"
    class="announcement-detail-dialog"
    align-center
    destroy-on-close
    @update:model-value="(v: boolean) => emit('update:modelValue', v)"
  >
    <div class="announcement-detail-body">
      <div class="announcement-detail-meta">
        <el-avatar :size="40" :src="publisherAvatar" class="announcement-publisher-avatar">
          {{ avatarFallback(publisherDisplay) }}
        </el-avatar>
        <div class="announcement-detail-meta-text">
          <div class="announcement-publisher-name">{{ publisherDisplay }}</div>
          <div v-if="publishTime" class="announcement-publish-time">{{ publishTime }}</div>
        </div>
      </div>
      <div class="announcement-detail-content">{{ content }}</div>
    </div>
    <template #footer>
      <el-button type="primary" class="announcement-done-btn" @click="emit('done')">完成</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import '../styles/chat-dialogs.css'
defineProps<{
  modelValue: boolean
  publisherAvatar?: string
  publisherDisplay: string
  publishTime: string
  content?: string
  avatarFallback: (name?: string | null) => string
}>()

const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  done: []
}>()
</script>
