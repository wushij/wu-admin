<template>
<!-- eslint-disable vue/no-mutating-props TODO(debt-props): 搬迁完成后专项 A 统一改为 defineModel/emit -->
<view class="config-sms-wrap">
  <ConfigSectionCard title="基础配置">
    <view class="form-panel form-panel--flat">
      <FormCell label="启用短信" switch-cell>
        <switch :checked="smsDraft.enabled" :disabled="!canEdit" @change="onSmsSwitch('enabled', $event)" />
      </FormCell>
      <FormCell label="短信服务商" clickable boxed arrow @click="pickProvider">
        <text class="picker-value">{{ providerLabel }}</text>
      </FormCell>
      <FormCell
        v-model="smsDraft.accessKeyId"
        label="AccessKeyId"
        editable
        boxed
        placeholder="阿里云 AccessKeyId / 腾讯云 SecretId"
        :disabled="!canEdit"
      />
      <FormCell
        v-model="smsDraft.accessKeySecret"
        label="AccessKeySecret"
        editable
        boxed
        password
        hide-toggle
        :placeholder="secretPlaceholder(secretConfigured?.['sms.accessKeySecret'], ' AccessKeySecret', '阿里云 AccessKeySecret / 腾讯云 SecretKey')"
        :disabled="!canEdit"
      />
      <FormCell v-model="smsDraft.signName" label="签名" editable boxed placeholder="控制台已审核的短信签名" :disabled="!canEdit" />
      <FormCell v-if="smsDraft.provider === 'tencent'" v-model="smsDraft.tencentAppId" label="腾讯云 AppId" editable boxed placeholder="SmsSdkAppId" :disabled="!canEdit" />
      <FormCell v-if="smsDraft.provider === 'aliyunAuth'" label="验证码有效期(分钟)">
        <NumberStepper v-model="smsDraft.codeExpireMinutes" :min="1" :max="30" :disabled="!canEdit" />
      </FormCell>
    </view>
  </ConfigSectionCard>

  <ConfigSectionCard title="模板配置">
    <view class="form-panel form-panel--flat">
      <template v-if="smsDraft.provider === 'aliyunAuth'">
        <FormCell v-model="smsDraft.templateVerifyCode" label="登录/注册" editable boxed :disabled="!canEdit" />
        <FormCell v-model="smsDraft.templateModifyPhone" label="修改绑定手机" editable boxed :disabled="!canEdit" />
        <FormCell v-model="smsDraft.templateResetPassword" label="重置密码" editable boxed :disabled="!canEdit" />
        <FormCell v-model="smsDraft.templateBindPhone" label="绑定新手机" editable boxed :disabled="!canEdit" />
        <FormCell v-model="smsDraft.templateVerifyBindPhone" label="验证绑定手机" editable boxed :disabled="!canEdit" last />
      </template>
      <template v-else>
        <FormCell v-model="smsDraft.templateVerifyCode" label="验证码模板 ID" editable boxed :disabled="!canEdit" />
        <FormCell v-model="smsDraft.templateResetPassword" label="重置密码模板 ID" editable boxed :disabled="!canEdit" last />
      </template>
    </view>
  </ConfigSectionCard>

  <ConfigSectionCard v-if="canEdit" title="测试发送">
    <view class="form-panel form-panel--flat">
      <FormCell v-if="smsDraft.provider === 'aliyunAuth'" label="模板" clickable boxed arrow @click="pickTestTemplate">
        <text class="picker-value">{{ testTemplateLabel }}</text>
      </FormCell>
      <view class="sms-test__row">
        <input v-model="phone" class="sms-test__input" type="number" :maxlength="11" placeholder="11 位手机号" />
        <button class="sms-test__btn" :loading="smsTesting" @click="sendTestSms">发送</button>
      </view>
      <text class="config-hint config-hint--inline">将发送随机 6 位验证码，用于测试配置是否正确</text>
    </view>
  </ConfigSectionCard>

  <ConfigSectionCard title="发送记录">
    <template #extra>
      <text class="sms-logs__more" @click="openSmsLogs">查看全部</text>
    </template>
    <view class="sms-logs-list">
      <ListCard v-for="log in recentSmsLogs" :key="log.id || `${log.phone}-${log.createTime}`">
        <view class="list-card__top">
          <text class="list-card__title">{{ log.phone }}</text>
          <DictTag :label="smsStatusText(log.status)" :effect="log.status === 1 ? 'success' : log.status === 2 ? 'danger' : 'warning'" />
        </view>
        <text class="list-card__sub">验证码 {{ log.content || '—' }} · {{ log.createTime || '—' }}</text>
      </ListCard>
      <EmptyState v-if="!recentSmsLogs.length" title="暂无发送记录" icon="contact-o" />
    </view>
  </ConfigSectionCard>

  <AppInlineAlert
    class="sms-alert"
    text="填写密钥与模板后请点击页底「保存全部」，保存后再测试发送。"
  />
</view>
</template>

<script setup lang="ts">
import ConfigSectionCard from '@/platform/config/settings/components/common/ConfigSectionCard.vue'
import { DictTag } from '@/platform/iam'
import AppInlineAlert from '@/shared/ui/feedback/AppInlineAlert.vue'
import EmptyState from '@/shared/ui/primitives/EmptyState.vue'
import FormCell from '@/shared/ui/forms/FormCell.vue'
import ListCard from '@/shared/ui/lists/ListCard.vue'
import NumberStepper from '@/shared/ui/forms/NumberStepper.vue'

import { computed } from 'vue'
import { secretPlaceholder } from '@/platform/config/settings/utils/secret'
import type { SmsAdminConfig, SmsLogRecord } from '@/platform/config/settings/types'

const props = defineProps<{
  smsDraft: SmsAdminConfig
  canEdit: boolean
  smsTesting: boolean
  providerLabel: string
  testTemplateLabel: string
  testSmsPhone: string
  recentSmsLogs: SmsLogRecord[]
  secretConfigured?: Record<string, boolean>
  onSmsSwitch: (key: keyof SmsAdminConfig, e: { detail: { value: boolean } }) => void
  pickProvider: () => void
  pickTestTemplate: () => void
  sendTestSms: () => void
  openSmsLogs: () => void
  smsStatusText: (status: number | undefined) => string
}>()

const emit = defineEmits<{ 'update:testSmsPhone': [value: string] }>()

const phone = computed({
  get: () => props.testSmsPhone,
  set: (value: string) => emit('update:testSmsPhone', value),
})
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;

.config-sms-wrap {
  padding-bottom: 8rpx;
}

.sms-test__row {
  display: flex;
  gap: 16rpx;
  padding: 8rpx 32rpx 16rpx;
}

.sms-test__input {
  flex: 1;
  height: 72rpx;
  padding: 0 20rpx;
  border-radius: $radius-sm;
  background: $color-bg-muted;
  font-size: $font-size-base;
}

.sms-test__btn {
  flex-shrink: 0;
  height: 72rpx;
  line-height: 72rpx;
  padding: 0 28rpx;
  border-radius: $radius-sm;
  background: $color-primary;
  color: #fff;
  font-size: $font-size-base;
}

.sms-logs-list {
  padding: 12rpx 20rpx 20rpx;
}

.sms-logs__more {
  font-size: $font-size-sm;
  color: $color-primary;
  padding-right: 8rpx;
}

.config-hint {
  display: block;
  padding: 0 32rpx 20rpx;
  font-size: $font-size-xs;
  color: $color-text-secondary;
  line-height: 1.55;
  background: $color-bg-muted;
}

.config-hint--inline {
  display: block;
  padding: 0 32rpx 20rpx;
  background: $color-bg-card;
}

.sms-alert {
  margin-top: 8rpx;
}
</style>
