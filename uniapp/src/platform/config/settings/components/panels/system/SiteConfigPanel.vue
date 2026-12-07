<template>
<!-- eslint-disable vue/no-mutating-props TODO(debt-props): 搬迁完成后专项 A 统一改为 defineModel/emit -->
<view class="form-panel">
  <FormCell v-model="siteDraft.platformName" label="平台名称" editable boxed placeholder="请输入平台名称" :disabled="!canEdit" />
  <FormCell v-model="siteDraft.platformSubtitle" label="平台副标题" editable boxed placeholder="请输入平台副标题" :disabled="!canEdit" />
  <FormCell v-model="siteDraft.loginWelcome" label="登录页标题" editable boxed placeholder="登录页欢迎主标题" :disabled="!canEdit" />
  <FormCell v-model="siteDraft.registerTitle" label="注册页标题" editable boxed placeholder="注册页主标题" :disabled="!canEdit" />
  <FormCell v-model="siteDraft.copyright" label="页脚版权" editable boxed placeholder="Copyright © 2026 Admin Platform" :disabled="!canEdit" />
  <FormCell label="ICP备案展示" hint="关闭后页脚不展示" switch-cell :last="!siteDraft.icpEnabled">
    <switch :checked="siteDraft.icpEnabled" :disabled="!canEdit" color="#6366f1" @change="siteDraft.icpEnabled = $event.detail.value" />
  </FormCell>
  <template v-if="siteDraft.icpEnabled">
    <FormCell v-model="siteDraft.icpNumber" label="ICP备案号" editable boxed placeholder="粤ICP备XXXXXXXX号-1" :disabled="!canEdit" />
    <FormCell v-model="siteDraft.icpUrl" label="工信部链接" editable boxed placeholder="https://beian.miit.gov.cn" :disabled="!canEdit" last />
  </template>
</view>
</template>

<script setup lang="ts">
import FormCell from '@/shared/ui/forms/FormCell.vue'
import type { SiteAdminConfig } from '@/platform/config/settings/types'

defineProps<{
  siteDraft: SiteAdminConfig
  canEdit: boolean
}>()
</script>
