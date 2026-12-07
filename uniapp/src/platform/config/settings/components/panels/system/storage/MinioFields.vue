<template>
<!-- eslint-disable vue/no-mutating-props TODO(debt-props): 搬迁完成后专项 A 统一改为 defineModel/emit -->
<FormCell v-model="storageForm.minioEndpoint" label="服务端点" editable boxed :disabled="!canEdit" placeholder="http://127.0.0.1:9000" />
<FormCell v-model="storageForm.minioBucket" label="存储桶" editable boxed :disabled="!canEdit" placeholder="wu-admin" />
<FormCell
  v-model="storageForm.minioAccessKey"
  label="AccessKey"
  editable
  boxed
  :disabled="!canEdit"
  :placeholder="secretPlaceholder(secretConfigured?.['file.minioAccessKey'], ' AccessKey', '请输入 AccessKey')"
/>
<FormCell
  v-model="storageForm.minioSecretKey"
  label="SecretKey"
  editable
  boxed
  password
  hide-toggle
  :disabled="!canEdit"
  :placeholder="storageForm.minioSecretKeyConfigured ? '已配置有效密钥（留空保持不变）' : '请输入 SecretKey'"
/>
<FormCell v-model="storageForm.minioDomain" label="外网访问域名" editable boxed :disabled="!canEdit" placeholder="选填" last />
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
