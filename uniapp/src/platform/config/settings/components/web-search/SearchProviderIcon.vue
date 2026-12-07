<template>
  <ProviderBrandIcon
    :provider="providerType"
    :size="size"
    :bg="bgColor"
    :rounded="rounded"
  />
</template>

<script setup lang="ts">
import { computed } from 'vue'
import ProviderBrandIcon from '@/shared/ui/icons/ProviderBrandIcon.vue'

export type SearchProviderIconType = 'deepseek' | 'tavily' | 'custom' | 'http'

const props = withDefaults(
  defineProps<{
    type: SearchProviderIconType
    size?: number
    bg?: string
    rounded?: boolean
  }>(),
  { size: 44, bg: '', rounded: true },
)

const DEFAULT_BG: Record<string, string> = {
  deepseek: 'rgba(77, 107, 254, 0.12)',
  tavily: 'rgba(16, 66, 255, 0.12)',
  http: 'rgba(100, 116, 139, 0.12)',
  custom: 'rgba(100, 116, 139, 0.12)',
}

const providerType = computed(() => (props.type === 'custom' ? 'http' : props.type))
const bgColor = computed(() => props.bg || DEFAULT_BG[props.type] || DEFAULT_BG.http)
</script>
