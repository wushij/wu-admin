<template>
  <StatusTag v-if="show" :label="displayLabel" :effect="tagEffect" />
</template>

<script setup lang="ts">
import { computed, watch } from 'vue'
import StatusTag from '@/shared/ui/primitives/StatusTag.vue'
import {
  getDictLabel,
  getDictListClass,
  listClassToTagType,
  useDict,
} from '@/shared/dict/useDict'

const props = defineProps<{
  label?: string
  dictType?: string
  value?: string | number | null
  effect?: 'default' | 'success' | 'warning' | 'danger' | 'primary'
}>()

const typeRef = computed(() => props.dictType || '')
const { load } = useDict(typeRef)

const displayLabel = computed(() => {
  if (props.label) return props.label
  if (props.dictType) return getDictLabel(props.dictType, props.value)
  return '—'
})

const tagEffect = computed(() => {
  if (props.effect) return props.effect
  if (props.dictType) return listClassToTagType(getDictListClass(props.dictType, props.value))
  return 'default'
})

const show = computed(() => displayLabel.value && displayLabel.value !== '—')

watch(
  () => props.dictType,
  () => {
    if (props.dictType) load(true)
  },
)
</script>
