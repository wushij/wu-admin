<template>
  <!-- eslint-disable vue/no-mutating-props -- TODO(debt-props): 搬迁完成后统一改为 emit/v-model -->
  <el-form
    label-width="140px"
    class="config-form"
    :disabled="disabled"
    autocomplete="off"
    @submit.prevent
  >
    <el-form-item label="服务端点 (Endpoint)">
      <el-input
        v-model="form.minioEndpoint"
        placeholder="例如：http://127.0.0.1:9000 或 https://minio.example.com"
      />
      <div class="form-tip">MinIO 服务的 API 地址（包含 http:// 或 https:// 协议头）</div>
    </el-form-item>
    <el-form-item label="存储桶 (Bucket)">
      <el-input
        v-model="form.minioBucket"
        placeholder="例如：wu-admin（不存在时将自动创建）"
      />
    </el-form-item>
    <el-form-item label="AccessKey">
      <el-input
        v-model="form.minioAccessKey"
        placeholder="MinIO 访问密钥 AccessKey"
        autocomplete="off"
        name="storage-minio-ak"
      />
    </el-form-item>
    <el-form-item label="SecretKey">
      <el-input
        v-model="form.minioSecretKey"
        type="password"
        autocomplete="new-password"
        name="storage-minio-sk"
        :placeholder="form.minioSecretKeyConfigured ? '已配置有效密钥（填入新值覆盖，保留不变请留空）' : '请输入 MinIO SecretKey'"
      />
    </el-form-item>
    <el-form-item label="外网访问域名">
      <el-input
        v-model="form.minioDomain"
        placeholder="例如：https://oss.example.com（选填，用于客户端直接访问与 CDN 加速）"
      />
      <div class="form-tip">选填，配置后文件 URL 将直接拼接该域名；未配置时使用服务端点</div>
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
