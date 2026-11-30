<template>
  <text v-if="show" class="dict-tag" :class="`dict-tag--${tagEffect}`">{{ displayLabel }}</text>
</template>

<script setup lang="ts">
import { computed, watch } from 'vue'
import {
  getDictLabel,
  getDictListClass,
  listClassToTagType,
  useDict,
} from '@/composables/base/useDict'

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

<style lang="scss" scoped>
.dict-tag {
  display: inline-flex;
  align-items: center;
  padding: 4rpx 18rpx;
  border-radius: $radius-full;
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;
  line-height: 1.4;
}

.dict-tag--default {
  color: $color-text-secondary;
  background: $color-info-bg;
}

.dict-tag--primary {
  color: $color-primary;
  background: $color-primary-muted;
}

.dict-tag--success {
  color: #059669;
  background: $color-success-bg;
}

.dict-tag--warning {
  color: #d97706;
  background: $color-warning-bg;
}

.dict-tag--danger {
  color: #dc2626;
  background: $color-danger-bg;
}
</style>
