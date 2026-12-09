<template>
  <ErrorState
    code="503"
    title="服务暂不可用"
    desc="网络连接异常或安全服务正在恢复，请稍后重试（您的登录状态未被清除）"
    retryable
  />
</template>

<script setup lang="ts">
import ErrorState from './ErrorState.vue'
</script>
