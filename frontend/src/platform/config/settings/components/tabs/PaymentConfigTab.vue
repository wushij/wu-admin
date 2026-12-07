<template>
  <div>
    <div class="sms-config-layout">
      <!-- 左侧：微信 / 支付宝渠道配置 -->
      <div class="sms-config-left">
        <el-collapse class="pay-collapse pay-collapse--full">
          <el-collapse-item name="wechatPay">
            <template #title>
              <div class="pay-collapse-title">
                <AiProviderIcon provider="wechat" :size="18" />
                <span>微信支付</span>
                <el-tag :type="draft.wechatPay.enabled ? 'success' : 'info'" size="small" round>
                  {{ draft.wechatPay.enabled ? '已启用' : '已停用' }}
                </el-tag>
              </div>
            </template>
            <el-form :model="draft.wechatPay" label-width="124px" class="config-form wide-form" autocomplete="off" @submit.prevent>
              <el-form-item label="启用"><el-switch v-model="draft.wechatPay.enabled" :disabled="!canEdit" /></el-form-item>
              <el-form-item label="商户号">
                <el-input v-model="draft.wechatPay.mchId" name="wxpay-mch-id" autocomplete="off" placeholder="请输入商户号" :disabled="!canEdit" />
              </el-form-item>
              <el-form-item label="AppID">
                <el-input v-model="draft.wechatPay.appId" name="wxpay-app-id" autocomplete="off" placeholder="微信支付 AppID（非登录账号）" :disabled="!canEdit" />
              </el-form-item>
              <el-form-item label="APIv3 密钥">
                <el-input
                  v-model="draft.wechatPay.apiV3Key"
                  name="wxpay-api-v3-key"
                  type="password"
                  autocomplete="new-password"
                  :placeholder="secretPlaceholder(isSecretConfigured('payment.wechatPay.apiV3Key'), ' APIv3 密钥', '32 位 APIv3 密钥')"
                  :disabled="!canEdit"
                />
              </el-form-item>
              <el-form-item label="商户私钥">
                <el-input
                  v-model="draft.wechatPay.privateKey"
                  name="wxpay-private-key"
                  type="textarea"
                  :rows="4"
                  autocomplete="off"
                  :placeholder="secretPlaceholder(isSecretConfigured('payment.wechatPay.privateKey'), '商户私钥', '-----BEGIN PRIVATE KEY----- ... -----END PRIVATE KEY-----')"
                  :disabled="!canEdit"
                />
              </el-form-item>
              <el-form-item label="证书序列号">
                <el-input v-model="draft.wechatPay.certSerialNo" name="wxpay-cert-serial" autocomplete="off" placeholder="商户 API 证书序列号" :disabled="!canEdit" />
              </el-form-item>
              <el-form-item label="微信支付公钥ID">
                <el-input
                  v-model="draft.wechatPay.publicKeyId"
                  name="wxpay-public-key-id"
                  autocomplete="off"
                  placeholder="选填（PUB_KEY_ID_...），填写后启用微信支付公钥模式"
                  :disabled="!canEdit"
                />
              </el-form-item>
              <el-form-item label="微信支付公钥">
                <el-input
                  v-model="draft.wechatPay.publicKey"
                  name="wxpay-public-key"
                  type="textarea"
                  :rows="3"
                  autocomplete="off"
                  placeholder="选填（与公钥 ID 配套使用；留空则自动使用平台证书模式）"
                  :disabled="!canEdit"
                />
              </el-form-item>
              <el-form-item label="回调地址">
                <el-input v-model="draft.wechatPay.notifyUrl" name="wxpay-notify-url" autocomplete="off" :placeholder="defaultWechatNotifyUrl" :disabled="!canEdit" />
                <span class="unit">须公网 HTTPS，对应 POST /api/pay/notify/wechat（支付与退款共用）</span>
              </el-form-item>
              <el-form-item v-if="draft.wechatPay.enabled && canEdit" label="测试支付">
                <el-button type="primary" :loading="paymentTesting" @click="$emit('testPayment', 'wechat')">生成测试订单</el-button>
              </el-form-item>
            </el-form>
          </el-collapse-item>

          <el-collapse-item name="alipayPay">
            <template #title>
              <div class="pay-collapse-title">
                <AiProviderIcon provider="alipay" :size="18" />
                <span>支付宝支付</span>
                <el-tag :type="draft.alipay.enabled ? 'success' : 'info'" size="small" round>
                  {{ draft.alipay.enabled ? '已启用' : '已停用' }}
                </el-tag>
              </div>
            </template>
            <el-form :model="draft.alipay" label-width="124px" class="config-form wide-form" autocomplete="off" @submit.prevent>
              <el-form-item label="启用"><el-switch v-model="draft.alipay.enabled" :disabled="!canEdit" /></el-form-item>
              <el-form-item label="AppID">
                <el-input v-model="draft.alipay.appId" name="alipay-app-id" autocomplete="off" placeholder="支付宝 AppID" :disabled="!canEdit" />
              </el-form-item>
              <el-form-item label="应用私钥">
                <el-input
                  v-model="draft.alipay.privateKey"
                  name="alipay-private-key"
                  type="textarea"
                  :rows="4"
                  autocomplete="off"
                  :placeholder="secretPlaceholder(isSecretConfigured('payment.alipay.privateKey'), '应用私钥', 'PKCS8 格式应用私钥')"
                  :disabled="!canEdit"
                />
              </el-form-item>
              <el-form-item label="支付宝公钥">
                <el-input
                  v-model="draft.alipay.publicKey"
                  name="alipay-public-key"
                  type="textarea"
                  :rows="4"
                  autocomplete="off"
                  placeholder="用于验签支付宝回调的公钥"
                  :disabled="!canEdit"
                />
              </el-form-item>
              <el-form-item label="签名类型">
                <el-select v-model="draft.alipay.signType" placeholder="请选择签名类型" style="width: 160px" :disabled="!canEdit">
                  <el-option label="RSA2" value="RSA2" /><el-option label="RSA" value="RSA" />
                </el-select>
              </el-form-item>
              <el-form-item label="网关地址">
                <el-select v-model="draft.alipay.gatewayUrl" placeholder="请选择网关地址" style="width: 100%; max-width: 480px" :disabled="!canEdit">
                  <el-option label="正式环境" value="https://openapi.alipay.com/gateway.do" />
                  <el-option label="沙箱环境" value="https://openapi-sandbox.dl.alipaydev.com/gateway.do" />
                </el-select>
              </el-form-item>
              <el-form-item label="回调地址">
                <el-input v-model="draft.alipay.notifyUrl" :placeholder="defaultAlipayNotifyUrl" :disabled="!canEdit" />
                <span class="unit">须公网 HTTPS，对应 POST /api/pay/notify/alipay（支付与退款共用）</span>
              </el-form-item>
              <el-form-item v-if="draft.alipay.enabled && canEdit" label="测试支付">
                <el-button type="primary" :loading="paymentTesting" @click="$emit('testPayment', 'alipay')">生成测试订单</el-button>
              </el-form-item>
            </el-form>
          </el-collapse-item>
        </el-collapse>

        <el-alert type="info" :closable="false" show-icon class="pay-tip-alert pay-tip-alert--full">
          填写后务必点击页底「保存全部」。
        </el-alert>
        <el-alert type="info" :closable="false" show-icon class="pay-tip-alert pay-tip-alert--full">
          测试订单金额固定 0.01 元。支付完成后可在右侧「支付记录」主动查单或发起微信/支付宝原路退款。
        </el-alert>
      </div>

      <!-- 右侧：支付与退款记录卡片 -->
      <div class="sms-config-right">
        <el-card shadow="never" class="sms-section-card">
          <template #header>
            <div class="sms-log-header">
              <span class="sms-card-title">支付记录</span>
              <div class="pay-log-header-actions">
                <el-button link type="primary" :loading="recentLoading" @click="$emit('refreshRecent')">刷新</el-button>
                <el-button link type="primary" @click="$emit('showAllPayOrders')">查看全部</el-button>
              </div>
            </div>
          </template>

          <div v-if="recentPayOrders.length" v-loading="recentLoading" class="pay-record-list">
            <div v-for="row in recentPayOrders" :key="row.orderNo" class="pay-record-item">
              <div class="pay-record-head">
                <AiProviderIcon
                  v-if="row.payType === 'wechat' || row.payType === 'alipay'"
                  :provider="row.payType"
                  :size="15"
                />
                <span class="pay-record-no" :title="row.orderNo">{{ row.orderNo }}</span>
                <el-tag :type="orderStatusTagType(row.status)" size="small" round>
                  {{ orderStatusText(row.status) }}
                </el-tag>
              </div>

              <div class="pay-record-meta">
                <span class="pay-record-time">{{ row.createTime || '—' }}</span>
                <span class="pay-record-money motion-tabular">
                  <span class="pay-record-amount">¥{{ formatMoney(row.amount, row.amountCents) }}</span>
                  <span v-if="(row.refundedCents ?? 0) > 0" class="pay-record-refunded">
                    已退 ¥{{ formatMoney(row.refundedAmount, row.refundedCents) }}
                  </span>
                </span>
              </div>

              <div class="pay-record-actions">
                <el-button
                  v-if="row.status === 'PENDING' || row.status === 'REFUNDING'"
                  plain
                  type="primary"
                  size="small"
                  :loading="syncingOrderNo === row.orderNo"
                  @click="$emit('syncOrder', row)"
                >
                  {{ row.status === 'PENDING' ? '查单' : '同步' }}
                </el-button>
                <el-button
                  v-if="canEdit && row.refundable"
                  plain
                  type="danger"
                  size="small"
                  @click="$emit('refundOrder', row)"
                >
                  退款
                </el-button>
                <el-button plain size="small" @click="$emit('viewDetail', row)">详情</el-button>
              </div>
            </div>
          </div>

          <el-empty v-else description="暂无支付记录" :image-size="64" />
        </el-card>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import AiProviderIcon from '@/shared/ui/icons/AiProviderIcon.vue'
import type { ConfigGroupMap, PayOrderRecord } from '@/platform/config/settings/types'
import { secretPlaceholder } from '@/platform/config/settings/utils/secret'

const draft = defineModel<ConfigGroupMap['payment']>('draft', { required: true })

const props = defineProps<{
  canEdit: boolean
  paymentTesting: boolean
  defaultWechatNotifyUrl: string
  defaultAlipayNotifyUrl: string
  secretConfigured?: Record<string, boolean>
  recentPayOrders: PayOrderRecord[]
  recentLoading: boolean
  syncingOrderNo: string
  orderStatusText: (status?: string) => string
  orderStatusTagType: (status?: string) => 'success' | 'warning' | 'danger' | 'info' | 'primary'
  formatMoney: (amount?: string, cents?: number) => string
}>()

defineEmits<{
  testPayment: [type: 'wechat' | 'alipay']
  refreshRecent: []
  showAllPayOrders: []
  syncOrder: [order: PayOrderRecord]
  refundOrder: [order: PayOrderRecord]
  viewDetail: [order: PayOrderRecord]
}>()

function isSecretConfigured(path: string): boolean {
  return props.secretConfigured?.[path] === true
}
</script>

<style scoped>
.pay-collapse--full,
.pay-tip-alert--full {
  max-width: none;
}

.pay-collapse-title {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
  font-weight: 600;
}

.pay-log-header-actions {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
}

.pay-record-list {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}

.pay-record-item {
  padding: var(--space-3);
  border: 1px solid var(--color-border-subtle);
  border-radius: var(--radius-md);
  background: var(--color-bg-subtle);
  transition: border-color 150ms var(--ease-out);
}

.pay-record-item:hover {
  border-color: var(--color-border);
}

.pay-record-head {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.pay-record-no {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: var(--font-mono);
  font-size: var(--text-caption);
  color: var(--color-text-primary);
}

.pay-record-meta {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--space-2);
  margin-top: 4px;
}

.pay-record-time {
  font-size: var(--text-caption);
  color: var(--color-text-muted);
}

.pay-record-money {
  display: inline-flex;
  align-items: baseline;
  gap: var(--space-2);
}

.pay-record-amount {
  font-weight: 600;
  color: var(--color-text-primary);
}

.pay-record-refunded {
  font-size: var(--text-caption);
  color: var(--color-danger);
}

.pay-record-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: var(--space-2);
  margin-top: var(--space-2);
}

.pay-record-actions .el-button + .el-button {
  margin-left: 0;
}
</style>
