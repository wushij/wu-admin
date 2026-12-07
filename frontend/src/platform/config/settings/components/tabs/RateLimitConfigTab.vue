<template>
  <!-- eslint-disable vue/no-mutating-props -- TODO(debt-props): 搬迁完成后统一改为 emit/v-model -->
  <el-form :model="draft" label-width="180px" class="config-form">
    <el-form-item label="验证码(次/分钟/IP)">
      <el-input-number v-model="draft.captchaPerIpMinute" :min="0" :max="200" :disabled="!canEdit" />
    </el-form-item>
    <el-form-item label="登录(次/分钟/IP)">
      <el-input-number v-model="draft.loginPerIpMinute" :min="0" :max="200" :disabled="!canEdit" />
    </el-form-item>
    <el-form-item label="注册(次/分钟/IP)">
      <el-input-number v-model="draft.registerPerIpMinute" :min="0" :max="200" :disabled="!canEdit" />
    </el-form-item>
    <el-divider content-position="left">应用层滑动窗口（兜底限流）</el-divider>
    <el-form-item label="业务 API(次/分钟/IP)">
      <el-input-number :model-value="draft.apiPerIpMinute ?? 240" :min="0" :max="2000" :disabled="!canEdit" @update:model-value="(v) => draft.apiPerIpMinute = Number(v) || 0" />
      <span class="unit">默认 240；0 表示不限制</span>
    </el-form-item>
    <el-form-item label="认证接口(次/分钟/IP)">
      <el-input-number :model-value="draft.authPerIpMinute ?? 60" :min="0" :max="600" :disabled="!canEdit" @update:model-value="(v) => draft.authPerIpMinute = Number(v) || 0" />
      <span class="unit">默认 60；0 表示不限制</span>
    </el-form-item>
    <el-form-item label="文件访问(次/分钟/IP)">
      <el-input-number :model-value="draft.filesPerIpMinute ?? 600" :min="0" :max="5000" :disabled="!canEdit" @update:model-value="(v) => draft.filesPerIpMinute = Number(v) || 0" />
      <span class="unit">默认 600；0 表示不限制</span>
    </el-form-item>
    <el-divider content-position="left">短信发送防刷</el-divider>
    <el-form-item label="短信(次/分钟/IP)">
      <el-input-number v-model="draft.smsPerIpMinute" :min="0" :max="200" :disabled="!canEdit" />
    </el-form-item>
    <el-form-item label="同号发送间隔(秒)">
      <el-input-number v-model="draft.smsSendIntervalSeconds" :min="30" :max="300" :disabled="!canEdit" />
    </el-form-item>
    <el-form-item label="同号每日上限(次)">
      <el-input-number v-model="draft.smsPerPhoneDaily" :min="0" :max="500" :disabled="!canEdit" />
      <span class="unit">0 表示不限制</span>
    </el-form-item>
    <el-form-item label="同 IP 每日上限(次)">
      <el-input-number v-model="draft.smsPerIpDaily" :min="0" :max="500" :disabled="!canEdit" />
      <span class="unit">0 表示不限制</span>
    </el-form-item>
    <el-divider content-position="left">AI 对话限流</el-divider>
    <el-form-item label="AI 对话(次/分钟/用户)">
      <el-input-number v-model="draft.aiChatPerUserMinute" :min="0" :max="200" :disabled="!canEdit" />
      <span class="unit">0 表示不限制</span>
    </el-form-item>
  </el-form>
</template>

<script setup lang="ts">
import type { ConfigGroupMap } from '@/platform/config/settings/types'

defineProps<{
  draft: ConfigGroupMap['rateLimit']
  canEdit: boolean
}>()
</script>
