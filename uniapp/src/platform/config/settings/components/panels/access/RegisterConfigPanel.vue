<template>
<!-- eslint-disable vue/no-mutating-props TODO(debt-props): 搬迁完成后专项 A 统一改为 defineModel/emit -->
<view class="form-panel">
  <FormCell label="开放注册" switch-cell>
    <switch :checked="registerDraft.enabled" :disabled="!canEdit" @change="onRegisterSwitch('enabled', $event)" />
  </FormCell>
  <FormCell label="注册验证码" switch-cell>
    <switch :checked="registerDraft.captchaEnabled" :disabled="!canEdit || !registerDraft.enabled" @change="onRegisterSwitch('captchaEnabled', $event)" />
  </FormCell>
  <FormCell v-if="registerDraft.enabled && registerDraft.captchaEnabled" label="验证码类型">
    <ConfigRadioGroup
      v-model="registerDraft.captchaType"
      :options="captchaTypeOptions"
      :disabled="!canEdit"
    />
  </FormCell>
  <FormCell label="密码最小长度">
    <NumberStepper v-model="registerDraft.minPasswordLength" :min="6" :max="32" :disabled="!canEdit || !registerDraft.enabled" />
  </FormCell>
  <FormCell label="默认角色" clickable boxed arrow @click="pickDefaultRole">
    <text class="picker-value">{{ defaultRoleLabel }}</text>
  </FormCell>
  <FormCell label="注册需审核" switch-cell :last="!registerDraft.needAudit">
    <switch :checked="registerDraft.needAudit" :disabled="!canEdit || !registerDraft.enabled" @change="onRegisterSwitch('needAudit', $event)" />
  </FormCell>
  <FormCell
    v-if="registerDraft.needAudit"
    label="审核人"
    hint="未选默认通知超管"
    clickable
    boxed
    arrow
    last
    @click="pickRegisterAuditors"
  >
    <text class="picker-value">{{ registerAuditorLabel }}</text>
  </FormCell>
</view>
</template>

<script setup lang="ts">
import ConfigRadioGroup from '@/platform/config/settings/components/common/ConfigRadioGroup.vue'
import FormCell from '@/shared/ui/forms/FormCell.vue'
import NumberStepper from '@/shared/ui/forms/NumberStepper.vue'

import type { RegisterAdminConfig } from '@/platform/config/settings/types'

defineProps<{
  registerDraft: RegisterAdminConfig
  canEdit: boolean
  captchaTypeOptions: { label: string; value: string }[]
  defaultRoleLabel: string
  registerAuditorLabel: string
  onRegisterSwitch: (key: keyof RegisterAdminConfig, e: { detail: { value: boolean } }) => void
  pickDefaultRole: () => void
  pickRegisterAuditors: () => void
}>()
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;


</style>
