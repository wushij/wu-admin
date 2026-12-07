<template>
  <text v-if="label" class="status-tag" :class="`status-tag--${effect}`">{{ label }}</text>
</template>

<script setup lang="ts">
/** 纯展示状态胶囊（DictTag 内部复用；business/payment 等零 iam 依赖场景直接使用） */
withDefaults(
  defineProps<{
    label?: string
    effect?: 'default' | 'success' | 'warning' | 'danger' | 'primary'
  }>(),
  { effect: 'default' },
)
</script>

<style lang="scss" scoped>
.status-tag {
  display: inline-flex;
  align-items: center;
  padding: 4rpx 18rpx;
  border-radius: $radius-full;
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;
  line-height: 1.4;
}

.status-tag--default {
  color: $color-text-secondary;
  background: $color-info-bg;
}

.status-tag--primary {
  color: $color-primary;
  background: $color-primary-muted;
}

.status-tag--success {
  color: #059669;
  background: $color-success-bg;
}

.status-tag--warning {
  color: #d97706;
  background: $color-warning-bg;
}

.status-tag--danger {
  color: #dc2626;
  background: $color-danger-bg;
}
</style>
