<template>
  <!-- eslint-disable vue/no-mutating-props -- TODO(debt-props): 搬迁完成后统一改为 emit/v-model -->
  <el-form
    label-width="140px"
    class="config-form"
    :disabled="disabled"
    autocomplete="off"
    @submit.prevent
  >
    <el-form-item label="地域节点 (Endpoint)">
      <el-input
        v-model="form.ossEndpoint"
        placeholder="例如：oss-cn-hangzhou.aliyuncs.com"
      />
      <div class="form-tip">阿里云 OSS 外网访问域名节点</div>
    </el-form-item>
    <el-form-item label="存储空间 (Bucket)">
      <el-input
        v-model="form.ossBucket"
        placeholder="例如：wuadmin-bucket"
      />
    </el-form-item>
    <el-form-item label="AccessKey ID">
      <el-input
        v-model="form.ossAccessKeyId"
        placeholder="LTAIxxxxxxxxxxxxxxxx"
        autocomplete="off"
        name="storage-oss-ak"
      />
    </el-form-item>
    <el-form-item label="AccessKey Secret">
      <el-input
        v-model="form.ossAccessKeySecret"
        type="password"
        autocomplete="new-password"
        name="storage-oss-sk"
        :placeholder="form.ossAccessKeySecretConfigured ? '已配置有效密钥（填入新值覆盖，保留不变请留空）' : '请输入 AccessKey Secret'"
      />
    </el-form-item>
    <el-form-item label="自定义域名">
      <el-input
        v-model="form.ossDomain"
        placeholder="例如：https://oss.example.com（选填）"
      />
      <div class="form-tip">选填，用户绑定在 OSS 上的独立加速域名</div>
    </el-form-item>
  </el-form>
</template>

<script setup lang="ts">
import type { StorageFormState } from './types'

defineProps<{
  form: StorageFormState
  disabled: boolean
}>()
</script>
