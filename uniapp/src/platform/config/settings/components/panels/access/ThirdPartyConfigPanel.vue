<template>
<!-- eslint-disable vue/no-mutating-props TODO(debt-props): 搬迁完成后专项 A 统一改为 defineModel/emit -->
<view class="config-collapse-wrap">
  <CollapsePanel title="微信登录">
    <template #icon>
      <ProviderBrandIcon provider="wechat" :size="36" />
    </template>
    <view class="form-panel form-panel--flat">
      <FormCell label="启用" switch-cell><switch :checked="thirdDraft.wechat.enabled" :disabled="!canEdit" @change="onThirdSwitch('wechat', 'enabled', $event)" /></FormCell>
      <FormCell v-model="thirdDraft.wechat.appId" label="AppID" editable boxed placeholder="微信开放平台 AppID" :disabled="!canEdit" />
      <FormCell
        v-model="thirdDraft.wechat.appSecret"
        label="AppSecret"
        editable
        boxed
        password
        hide-toggle
        :placeholder="secretPlaceholder(secretConfigured?.['thirdParty.wechat.appSecret'], ' AppSecret', '微信开放平台 AppSecret')"
        :disabled="!canEdit"
        last
      />
    </view>
  </CollapsePanel>
  <CollapsePanel title="支付宝登录">
    <template #icon>
      <ProviderBrandIcon provider="alipay" :size="36" />
    </template>
    <view class="form-panel form-panel--flat">
      <FormCell label="启用" switch-cell><switch :checked="thirdDraft.alipay.enabled" :disabled="!canEdit" @change="onThirdSwitch('alipay', 'enabled', $event)" /></FormCell>
      <FormCell v-model="thirdDraft.alipay.appId" label="AppID" editable boxed placeholder="支付宝应用 AppID" :disabled="!canEdit" />
      <view class="config-textarea">
        <text class="config-textarea__label">应用私钥</text>
        <textarea
          v-model="thirdDraft.alipay.privateKey"
          class="config-textarea__input"
          :placeholder="secretPlaceholder(secretConfigured?.['thirdParty.alipay.privateKey'], '应用私钥', '请输入应用私钥')"
          :disabled="!canEdit"
        />
      </view>
      <view class="config-textarea config-textarea--last">
        <text class="config-textarea__label">支付宝公钥</text>
        <textarea
          v-model="thirdDraft.alipay.publicKey"
          class="config-textarea__input"
          placeholder="请输入支付宝公钥"
          :disabled="!canEdit"
        />
      </view>
    </view>
  </CollapsePanel>
  <CollapsePanel title="GitHub 登录">
    <template #icon>
      <ProviderBrandIcon provider="github" :size="36" />
    </template>
    <view class="form-panel form-panel--flat">
      <FormCell label="启用" switch-cell><switch :checked="thirdDraft.github.enabled" :disabled="!canEdit" @change="onThirdSwitch('github', 'enabled', $event)" /></FormCell>
      <FormCell v-model="thirdDraft.github.clientId" label="Client ID" editable boxed placeholder="GitHub OAuth Client ID" :disabled="!canEdit" />
      <FormCell
        v-model="thirdDraft.github.clientSecret"
        label="Client Secret"
        editable
        boxed
        password
        hide-toggle
        :placeholder="secretPlaceholder(secretConfigured?.['thirdParty.github.clientSecret'], ' Client Secret', 'GitHub OAuth Client Secret')"
        :disabled="!canEdit"
        last
      />
    </view>
  </CollapsePanel>
  <CollapsePanel title="Google 登录">
    <template #icon>
      <ProviderBrandIcon provider="google" :size="36" />
    </template>
    <view class="form-panel form-panel--flat">
      <FormCell label="启用" switch-cell><switch :checked="thirdDraft.google.enabled" :disabled="!canEdit" @change="onThirdSwitch('google', 'enabled', $event)" /></FormCell>
      <FormCell v-model="thirdDraft.google.clientId" label="Client ID" editable boxed placeholder="OAuth Client ID" :disabled="!canEdit" />
      <FormCell
        v-model="thirdDraft.google.clientSecret"
        label="Client Secret"
        editable
        boxed
        password
        hide-toggle
        :placeholder="secretPlaceholder(secretConfigured?.['thirdParty.google.clientSecret'], '密钥', 'OAuth Client Secret')"
        :disabled="!canEdit"
      />
      <FormCell v-model="thirdDraft.google.redirectUri" label="重定向 URI" editable boxed placeholder="https://域名/api/auth/oauth/google/callback" :disabled="!canEdit" last />
      <text class="config-hint config-hint--inline">需与 Google 控制台回调地址一致</text>
    </view>
  </CollapsePanel>

  <WebSearchConfigPanel
    :third-draft="thirdDraft"
    :can-edit="canEdit"
    :secret-configured="secretConfigured"
  />

  <AppInlineAlert
    class="third-alert"
    text="修改后请点击页底「保存全部」生效。"
  />
</view>
</template>

<script setup lang="ts">
import CollapsePanel from '@/shared/ui/primitives/CollapsePanel.vue'
import ProviderBrandIcon from '@/shared/ui/icons/ProviderBrandIcon.vue'
import FormCell from '@/shared/ui/forms/FormCell.vue'
import AppInlineAlert from '@/shared/ui/feedback/AppInlineAlert.vue'
import WebSearchConfigPanel from '@/platform/config/settings/components/web-search/WebSearchConfigPanel.vue'

import { secretPlaceholder } from '@/platform/config/settings/utils/secret'
import type { ThirdPartyConfig } from '@/platform/config/settings/types'

defineProps<{
  thirdDraft: ThirdPartyConfig
  canEdit: boolean
  secretConfigured?: Record<string, boolean>
  onThirdSwitch: (provider: 'wechat' | 'alipay' | 'github' | 'google', key: string, e: { detail: { value: boolean } }) => void
}>()
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;

.config-textarea {
  padding: 20rpx 32rpx 24rpx;
  border-bottom: 1px solid $color-border-light;
  background: $color-bg-card;
}

.config-textarea--last {
  border-bottom: none;
}

.config-textarea__label {
  display: block;
  margin-bottom: 12rpx;
  font-size: $font-size-md;
  color: $color-text-primary;
  font-weight: $font-weight-semibold;
}

.config-textarea__input {
  width: 100%;
  min-height: 180rpx;
  padding: 20rpx;
  border-radius: $radius-md;
  background: $color-bg-muted;
  border: 1px solid $color-border-light;
  font-size: $font-size-sm;
  line-height: 1.55;
  color: $color-text-primary;
  box-sizing: border-box;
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

.third-alert {
  margin-top: 8rpx;
}
</style>
