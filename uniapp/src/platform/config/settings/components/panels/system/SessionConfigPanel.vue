<template>
<!-- eslint-disable vue/no-mutating-props TODO(debt-props): 搬迁完成后专项 A 统一改为 defineModel/emit -->
<view class="config-session-wrap">
  <view class="form-panel form-panel--session">
    <FormCell label="Token 有效期" hint="保存全部后生效">
      <NumberStepper v-model="sessionDraft.tokenExpireHours" :min="1" :max="720" :disabled="!canEdit" />
      <text class="config-unit">小时</text>
    </FormCell>
    <FormCell label="签名密钥有效期" hint="下次协商生效" last>
      <NumberStepper v-model="sessionDraft.sessionSignExpireHours" :min="1" :max="120" :disabled="!canEdit" />
      <text class="config-unit">小时</text>
    </FormCell>
  </view>
  <view class="session-alert-wrap">
    <AppInlineAlert
      text="建议：将签名密钥有效期与 Token 有效期设为相同的时长（例如 24 小时）。"
      tone="info"
    />
  </view>
</view>
</template>

<script setup lang="ts">
import FormCell from '@/shared/ui/forms/FormCell.vue'
import NumberStepper from '@/shared/ui/forms/NumberStepper.vue'
import AppInlineAlert from '@/shared/ui/feedback/AppInlineAlert.vue'
import type { SessionAdminConfig } from '@/platform/config/settings/types'

defineProps<{
  sessionDraft: SessionAdminConfig
  canEdit: boolean
}>()
</script>

<style lang="scss" scoped>
.config-session-wrap {
  margin-top: 16rpx;
}
</style>
