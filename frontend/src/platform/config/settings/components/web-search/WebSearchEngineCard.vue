<template>
  <div class="ws-engine-card" :class="{ 'is-disabled': !item.enabled }">
    <div class="ws-engine-card__brand" :style="{ background: meta.bg }">
      <AiProviderIcon :provider="meta.icon" :size="20" />
    </div>
    <div class="ws-engine-card__main">
      <div class="ws-engine-card__top">
        <span class="ws-engine-card__name">{{ item.name }}</span>
        <el-tag size="small" :type="item.protocol === 'openai_search' ? 'primary' : 'success'" effect="plain">
          {{ item.protocol === 'openai_search' ? 'OpenAI 联网' : 'HTTP JSON' }}
        </el-tag>
        <el-tag size="small" type="info" effect="plain">优先级 #{{ item.priority }}</el-tag>
      </div>
      <div class="ws-engine-card__url">{{ item.endpointUrl }}</div>
    </div>

    <div class="ws-engine-card__actions">
      <el-switch
        :model-value="item.enabled"
        size="small"
        :disabled="!canEdit"
        @update:model-value="(v: string | number | boolean) => emit('toggle-enabled', !!v)"
      />
      <el-button
        size="small"
        plain
        :loading="testing"
        :disabled="!canEdit"
        @click="emit('test')"
      >
        试搜
      </el-button>
      <el-button v-if="canEdit" size="small" plain @click="emit('edit')">编辑</el-button>
      <el-button v-if="canEdit" size="small" type="danger" plain @click="emit('remove')">删除</el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import AiProviderIcon from '@/shared/ui/icons/AiProviderIcon.vue'
import type { CustomWebSearchEngine } from '@/platform/config/settings/types'

defineProps<{
  item: CustomWebSearchEngine
  canEdit: boolean
  testing: boolean
  meta: { icon: string; bg: string }
}>()

const emit = defineEmits<{
  'toggle-enabled': [value: boolean]
  test: []
  edit: []
  remove: []
}>()
</script>
