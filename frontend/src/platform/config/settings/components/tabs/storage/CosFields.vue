<template>
  <!-- eslint-disable vue/no-mutating-props -- TODO(debt-props): 搬迁完成后统一改为 emit/v-model -->
  <el-form
    label-width="140px"
    class="config-form"
    :disabled="disabled"
    autocomplete="off"
    @submit.prevent
  >
    <el-form-item label="地域 (Region)">
      <el-input
        v-model="form.cosRegion"
        placeholder="例如：ap-guangzhou、ap-beijing 或 ap-shanghai"
      />
      <div class="form-tip">腾讯云 COS 存储桶所在的区域简称</div>
    </el-form-item>
    <el-form-item label="存储桶 (Bucket)">
      <el-input
        v-model="form.cosBucket"
        placeholder="例如：wuadmin-1250000000（包含 APPID）"
      />
    </el-form-item>
    <el-form-item label="SecretId">
      <el-input
        v-model="form.cosSecretId"
        placeholder="腾讯云 API 访问凭证 SecretId"
        autocomplete="off"
        name="storage-cos-sid"
      />
    </el-form-item>
    <el-form-item label="SecretKey">
      <el-input
        v-model="form.cosSecretKey"
        type="password"
        autocomplete="new-password"
        name="storage-cos-skey"
        :placeholder="form.cosSecretKeyConfigured ? '已配置有效密钥（填入新值覆盖，保留不变请留空）' : '请输入 SecretKey'"
      />
    </el-form-item>
    <el-form-item label="CDN加速域名">
      <el-input
        v-model="form.cosDomain"
        placeholder="例如：https://cos.example.com（选填）"
      />
      <div class="form-tip">选填，腾讯云自定义绑定域名或 CDN 加速域名</div>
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
