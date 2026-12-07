<template>
<!-- eslint-disable vue/no-mutating-props TODO(debt-props): 搬迁完成后专项 A 统一改为 defineModel/emit -->
<FormCell v-model="storageForm.cosRegion" label="地域" editable boxed :disabled="!canEdit" placeholder="ap-guangzhou" />
<FormCell v-model="storageForm.cosBucket" label="存储桶" editable boxed :disabled="!canEdit" />
<FormCell
  v-model="storageForm.cosSecretId"
  label="SecretId"
  editable
  boxed
  :disabled="!canEdit"
  :placeholder="secretPlaceholder(secretConfigured?.['file.cosSecretId'], ' SecretId', '请输入 SecretId')"
/>
<FormCell
  v-model="storageForm.cosSecretKey"
  label="SecretKey"
  editable
  boxed
  password
  hide-toggle
  :disabled="!canEdit"
  :placeholder="storageForm.cosSecretKeyConfigured ? '已配置有效密钥（留空保持不变）' : '请输入 SecretKey'"
/>
<FormCell v-model="storageForm.cosDomain" label="CDN 加速域名" editable boxed :disabled="!canEdit" placeholder="选填" last />
</template>

<script setup lang="ts">
import FormCell from '@/shared/ui/forms/FormCell.vue'
import { secretPlaceholder } from '@/platform/config/settings/utils/secret'
import type { StorageFormState } from '@/platform/config/settings/types'

defineProps<{
  storageForm: StorageFormState
  canEdit: boolean
  secretConfigured?: Record<string, boolean>
}>()
</script>
