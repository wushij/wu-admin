<template>
<!-- eslint-disable vue/no-mutating-props TODO(debt-props): 搬迁完成后专项 A 统一改为 defineModel/emit -->
<view class="config-collapse-wrap">
  <CollapsePanel title="微信支付">
    <template #icon>
      <ProviderBrandIcon provider="wechat" :size="36" />
    </template>
    <template #badge>
      <StatusTag :label="paymentDraft.wechatPay.enabled ? '已启用' : '已停用'" :effect="paymentDraft.wechatPay.enabled ? 'success' : 'default'" />
    </template>
    <view class="form-panel form-panel--flat">
      <FormCell label="启用" switch-cell><switch :checked="paymentDraft.wechatPay.enabled" :disabled="!canEdit" @change="onPaySwitch('wechatPay', 'enabled', $event)" /></FormCell>
      <FormCell v-model="paymentDraft.wechatPay.mchId" label="商户号" editable boxed placeholder="请输入商户号" :disabled="!canEdit" />
      <FormCell v-model="paymentDraft.wechatPay.appId" label="AppID" editable boxed placeholder="微信支付 AppID（非登录账号）" :disabled="!canEdit" />
      <FormCell
        v-model="paymentDraft.wechatPay.apiV3Key"
        label="APIv3 密钥"
        editable
        boxed
        password
        hide-toggle
        :placeholder="secretPlaceholder(secretConfigured?.['payment.wechatPay.apiV3Key'], ' APIv3 密钥', '32 位 APIv3 密钥')"
        :disabled="!canEdit"
      />
      <view class="config-textarea">
        <text class="config-textarea__label">商户私钥</text>
        <textarea
          v-model="paymentDraft.wechatPay.privateKey"
          class="config-textarea__input"
          :placeholder="secretPlaceholder(secretConfigured?.['payment.wechatPay.privateKey'], '商户私钥', '-----BEGIN PRIVATE KEY----- ... -----END PRIVATE KEY-----')"
          :disabled="!canEdit"
        />
      </view>
      <FormCell v-model="paymentDraft.wechatPay.certSerialNo" label="证书序列号" editable boxed placeholder="商户 API 证书序列号" :disabled="!canEdit" />
      <FormCell v-model="paymentDraft.wechatPay.publicKeyId" label="微信公钥ID(选填)" editable boxed placeholder="PUB_KEY_ID_..." :disabled="!canEdit" />
      <view class="config-textarea">
        <text class="config-textarea__label">微信支付公钥(选填)</text>
        <textarea
          v-model="paymentDraft.wechatPay.publicKey"
          class="config-textarea__input"
          placeholder="选填（与公钥 ID 配套使用；留空则自动使用平台证书模式）"
          :disabled="!canEdit"
        />
      </view>
      <FormCell v-model="paymentDraft.wechatPay.notifyUrl" label="回调地址" editable boxed placeholder="https://你的域名/api/pay/notify/wechat" :disabled="!canEdit" last />
      <text class="config-hint config-hint--inline">须公网 HTTPS，对应 POST /api/pay/notify/wechat（支付与退款共用）</text>
      <button v-if="canEdit && paymentDraft.wechatPay.enabled" class="config-test-btn" :loading="paymentTesting" @click="sendTestPayment('wechat')">测试微信支付</button>
    </view>
  </CollapsePanel>

  <CollapsePanel title="支付宝支付">
    <template #icon>
      <ProviderBrandIcon provider="alipay" :size="36" />
    </template>
    <template #badge>
      <StatusTag :label="paymentDraft.alipay.enabled ? '已启用' : '已停用'" :effect="paymentDraft.alipay.enabled ? 'success' : 'default'" />
    </template>
    <view class="form-panel form-panel--flat">
      <FormCell label="启用" switch-cell><switch :checked="paymentDraft.alipay.enabled" :disabled="!canEdit" @change="onPaySwitch('alipay', 'enabled', $event)" /></FormCell>
      <FormCell v-model="paymentDraft.alipay.appId" label="AppID" editable boxed placeholder="支付宝 AppID" :disabled="!canEdit" />
      <view class="config-textarea">
        <text class="config-textarea__label">应用私钥</text>
        <textarea
          v-model="paymentDraft.alipay.privateKey"
          class="config-textarea__input"
          :placeholder="secretPlaceholder(secretConfigured?.['payment.alipay.privateKey'], '应用私钥', 'PKCS8 格式应用私钥')"
          :disabled="!canEdit"
        />
      </view>
      <view class="config-textarea">
        <text class="config-textarea__label">支付宝公钥</text>
        <textarea
          v-model="paymentDraft.alipay.publicKey"
          class="config-textarea__input"
          placeholder="用于验签支付宝回调的公钥"
          :disabled="!canEdit"
        />
      </view>
      <FormCell label="签名类型" clickable boxed arrow @click="pickAlipaySign">
        <text class="picker-value">{{ paymentDraft.alipay.signType }}</text>
      </FormCell>
      <FormCell label="网关环境" clickable boxed arrow @click="pickAlipayGateway">
        <text class="picker-value">{{ alipayGatewayLabel }}</text>
      </FormCell>
      <FormCell v-model="paymentDraft.alipay.notifyUrl" label="回调地址" editable boxed placeholder="https://你的域名/api/pay/notify/alipay" :disabled="!canEdit" />
      <FormCell v-model="paymentDraft.alipay.returnUrl" label="同步跳转" editable boxed placeholder="选填，支付完成同步跳转地址" :disabled="!canEdit" last />
      <text class="config-hint config-hint--inline">须公网 HTTPS，对应 POST /api/pay/notify/alipay（支付与退款共用）</text>
      <button v-if="canEdit && paymentDraft.alipay.enabled" class="config-test-btn" :loading="paymentTesting" @click="sendTestPayment('alipay')">测试支付宝</button>
    </view>
  </CollapsePanel>

  <ConfigSectionCard title="支付记录">
    <template #icon>
      <IconFont name="balance-list-o" :size="36" color="#4f46e5" />
    </template>
    <template #extra>
      <view class="pay-records__extra">
        <text class="pay-records__action" @click="refreshPayOrders">
          {{ recentLoading ? '刷新中' : '刷新' }}
        </text>
        <text class="pay-records__action pay-records__action--primary" @click="openPayRecords">查看全部</text>
      </view>
    </template>
    <PaymentRecordsCard
      embedded
      :orders="recentPayOrders"
      :can-edit="canEdit"
      :syncing-order-no="paySyncingOrderNo"
      @sync="syncPayOrder"
      @refund="onRefundOrder"
      @detail="onDetailOrder"
    />
  </ConfigSectionCard>

  <AppInlineAlert
    text="保存全部后生效，测试订单固定 0.01 元，支持查单与原路退款。"
    tone="info"
  />
</view>
</template>

<script setup lang="ts">
import ConfigSectionCard from '@/platform/config/settings/components/common/ConfigSectionCard.vue'
import CollapsePanel from '@/shared/ui/primitives/CollapsePanel.vue'
import StatusTag from '@/shared/ui/primitives/StatusTag.vue'
import ProviderBrandIcon from '@/shared/ui/icons/ProviderBrandIcon.vue'
import IconFont from '@/shared/ui/icons/IconFont.vue'
import FormCell from '@/shared/ui/forms/FormCell.vue'
import AppInlineAlert from '@/shared/ui/feedback/AppInlineAlert.vue'

import type { PaymentConfig } from '@/platform/config/settings/types'
import { secretPlaceholder } from '@/platform/config/settings/utils/secret'
import { PaymentRecordsCard } from '@/business/payment'
import type { PayOrderRecord } from '@/business/payment'

const paymentDraft = defineModel<PaymentConfig>('paymentDraft', { required: true })

defineProps<{
  canEdit: boolean
  paymentTesting: boolean
  alipayGatewayLabel: string
  recentPayOrders: PayOrderRecord[]
  recentLoading?: boolean
  paySyncingOrderNo: string
  secretConfigured?: Record<string, boolean>
  onPaySwitch: (provider: 'wechatPay' | 'alipay', key: string, e: { detail: { value: boolean } }) => void
  pickAlipaySign: () => void
  pickAlipayGateway: () => void
  sendTestPayment: (type: 'wechat' | 'alipay') => void
  refreshPayOrders: () => void
  openPayRecords: () => void
  syncPayOrder: (order: PayOrderRecord) => void
  onRefundOrder: (order: PayOrderRecord) => void
  onDetailOrder: (order: PayOrderRecord) => void
}>()

</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;

.config-textarea {
  padding: 20rpx 32rpx 24rpx;
  border-bottom: 1px solid $color-border-light;
  background: $color-bg-card;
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
}

.config-hint--inline {
  background: $color-bg-card;
}

.config-test-btn {
  margin: 16rpx 32rpx 24rpx;
  background: $color-primary;
  color: #fff;
  border-radius: $radius-full;
  font-size: $font-size-base;

  &::after {
    border: none;
  }
}

.pay-records__extra {
  display: inline-flex;
  align-items: center;
  gap: 10rpx;
}

.pay-records__action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 48rpx;
  padding: 0 22rpx;
  line-height: 1;
  border-radius: $radius-full;
  border: 1px solid $color-border-light;
  background: $color-bg-card;
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;
  color: $color-text-regular;
}

.pay-records__action--primary {
  border-color: $color-primary-muted;
  background: $color-primary-muted;
  color: $color-primary;
}
</style>
