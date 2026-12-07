<template>
<!-- eslint-disable vue/no-mutating-props TODO(debt-props): 搬迁完成后专项 A 统一改为 defineModel/emit -->
<FormCell v-model="storageForm.localPath" label="存储根目录" editable boxed :disabled="!canEdit" placeholder="./data/uploads" />
<FormCell v-model="storageForm.localDomain" label="外网访问域名" editable boxed :disabled="!canEdit" placeholder="选填，如 https://files.example.com" last />
</template>

<script setup lang="ts">
import FormCell from '@/shared/ui/forms/FormCell.vue'
import type { StorageFormState } from '@/platform/config/settings/types'

defineProps<{
  storageForm: StorageFormState
  canEdit: boolean
}>()
</script>
