<template>
  <ModuleIcon :icon="icon" :theme="resolvedTheme" size="lg" />
</template>

<script setup lang="ts">
import { computed } from 'vue'
import ModuleIcon from '@/shared/ui/icons/ModuleIcon.vue'
import type { IconName } from '@/shared/ui/icons/iconfont'

const props = defineProps<{
  icon: IconName
  theme: string
}>()

const resolvedTheme = computed(() => {
  if (props.theme === 'chat') return 'cyan'
  if (props.theme === 'notice' || props.theme === 'announce') return 'notice'
  return props.theme
})
</script>
