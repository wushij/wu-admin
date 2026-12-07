<template>
<!-- eslint-disable vue/no-mutating-props TODO(debt-props): 搬迁完成后专项 A 统一改为 defineModel/emit -->
<FormCell v-model="storageForm.ossEndpoint" label="地域节点" editable boxed :disabled="!canEdit" placeholder="oss-cn-hangzhou.aliyuncs.com" />
<FormCell v-model="storageForm.ossBucket" label="存储空间" editable boxed :disabled="!canEdit" />
<FormCell
  v-model="storageForm.ossAccessKeyId"
  label="AccessKey ID"
  editable
  boxed
  :disabled="!canEdit"
  :placeholder="secretPlaceholder(secretConfigured?.['file.ossAccessKeyId'], ' AccessKey ID', '请输入 AccessKey ID')"
/>
<FormCell
  v-model="storageForm.ossAccessKeySecret"
  label="AccessKey Secret"
  editable
  boxed
  password
  hide-toggle
  :disabled="!canEdit"
  :placeholder="storageForm.ossAccessKeySecretConfigured ? '已配置有效密钥（留空保持不变）' : '请输入 AccessKey Secret'"
/>
<FormCell v-model="storageForm.ossDomain" label="自定义域名" editable boxed :disabled="!canEdit" placeholder="选填" last />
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
