<template>
  <!-- eslint-disable vue/no-mutating-props -- TODO(debt-props): 搬迁完成后统一改为 emit/v-model -->
  <el-form
    label-width="140px"
    class="config-form"
    :disabled="disabled"
    autocomplete="off"
    @submit.prevent
  >
    <el-form-item label="存储根目录">
      <el-input
        v-model="form.localPath"
        placeholder="例如：./data/uploads 或绝对路径（留空使用默认目录）"
      />
      <div class="form-tip">服务端本地存储文件的存放根目录，支持相对或绝对路径</div>
    </el-form-item>
    <el-form-item label="外网访问域名">
      <el-input
        v-model="form.localDomain"
        placeholder="例如：https://static.example.com（选填，留空走默认系统接口）"
      />
      <div class="form-tip">留空时系统默认通过当前后端网关 /files/ 路由提供静态文件读取</div>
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
