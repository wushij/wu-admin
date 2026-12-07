<template>
  <PermissionBlock v-if="!allowed" />
  <view v-else class="page-padded config-page">
    <ModuleDarkHero title="系统配置" subtitle="修改后请点击「保存全部」生效" icon="setting-o" theme="config" />
    <SegmentTabs v-model="tab" :tabs="tabs" scroll />

    <ListLoading v-if="loading" />

    <scroll-view v-else scroll-y class="config-page__scroll">
      <view class="config-page__scroll-inner">
      <!-- 站点 -->
      <SiteConfigPanel
        v-if="tab === 'site'"
        :site-draft="siteDraft"
        :can-edit="canEdit"
      />

      <!-- 会话 -->
      <SessionConfigPanel
        v-else-if="tab === 'session'"
        :session-draft="sessionDraft"
        :can-edit="canEdit"
      />

      <!-- 文件 -->
      <FileConfigPanel
        v-else-if="tab === 'file'"
        :file-draft="fileDraft"
        :can-edit="canEdit"
        :secret-configured="secretConfigured"
        :storage-form="storageForm"
        :storage-engine="storageEngine"
        :storage-active-type="storageActiveType"
        :storage-healthy="storageHealthy"
        :storage-saving="storageSaving"
        :storage-testing="storageTesting"
        :storage-engine-options="storageEngineOptions"
        :storage-active-label="storageActiveLabel"
        :storage-selected-label="storageSelectedLabel"
        :platform-max-file-mb="platformMaxFileMb"
        :select-storage-engine="selectStorageEngine"
        :test-storage-connection="testStorageConnection"
        :save-storage-config="saveStorageConfig"
      />

      <!-- 限流 -->
      <RateLimitConfigPanel
        v-else-if="tab === 'rateLimit'"
        :rate-draft="rateDraft"
        :can-edit="canEdit"
      />

      <!-- 登录 -->
      <LoginConfigPanel
        v-else-if="tab === 'login'"
        :login-draft="loginDraft"
        :sms-draft="smsDraft"
        :email-draft="emailDraft"
        :can-edit="canEdit"
        :captcha-type-options="captchaTypeOptions"
        :on-login-switch="onLoginSwitch"
      />

      <!-- 注册 -->
      <RegisterConfigPanel
        v-else-if="tab === 'register'"
        :register-draft="registerDraft"
        :can-edit="canEdit"
        :captcha-type-options="captchaTypeOptions"
        :default-role-label="defaultRoleLabel"
        :register-auditor-label="registerAuditorLabel"
        :on-register-switch="onRegisterSwitch"
        :pick-default-role="pickDefaultRole"
        :pick-register-auditors="pickRegisterAuditors"
      />

      <!-- 第三方 -->
      <ThirdPartyConfigPanel
        v-else-if="tab === 'thirdParty'"
        :third-draft="thirdDraft"
        :can-edit="canEdit"
        :secret-configured="secretConfigured"
        :on-third-switch="onThirdSwitch"
      />

      <!-- 支付 -->
      <PaymentConfigPanel
        v-else-if="tab === 'payment'"
        v-model:payment-draft="paymentDraft"
        :can-edit="canEdit"
        :secret-configured="secretConfigured"
        :payment-testing="paymentTesting"
        :alipay-gateway-label="alipayGatewayLabel"
        :recent-pay-orders="recentPayOrders"
        :recent-loading="recentPayLoading"
        :pay-syncing-order-no="paySyncingOrderNo"
        :on-pay-switch="onPaySwitch"
        :pick-alipay-sign="pickAlipaySign"
        :pick-alipay-gateway="pickAlipayGateway"
        :send-test-payment="sendTestPayment"
        :refresh-pay-orders="loadRecentPayOrders"
        :open-pay-records="openPayRecords"
        :sync-pay-order="syncPayOrderAction"
        :on-refund-order="openRefundModal"
        :on-detail-order="openOrderDetail"
      />

      <!-- 短信 -->
      <SmsConfigPanel
        v-else-if="tab === 'sms'"
        :sms-draft="smsDraft"
        :can-edit="canEdit"
        :secret-configured="secretConfigured"
        :sms-testing="smsTesting"
        :provider-label="providerLabel"
        :test-template-label="testTemplateLabel"
        v-model:test-sms-phone="testSmsPhone"
        :recent-sms-logs="recentSmsLogs"
        :on-sms-switch="onSmsSwitch"
        :pick-provider="pickProvider"
        :pick-test-template="pickTestTemplate"
        :send-test-sms="sendTestSms"
        :open-sms-logs="openSmsLogs"
        :sms-status-text="smsStatusText"
      />

      <!-- 邮件 -->
      <EmailConfigPanel
        v-else-if="tab === 'email'"
        :email-draft="emailDraft"
        :can-edit="canEdit"
        :secret-configured="secretConfigured"
        :email-testing="emailTesting"
        v-model:test-email-to="testEmailTo"
        :email-provider-label="emailProviderLabel"
        :email-security-label="emailSecurityLabel"
        :email-encoding-label="emailEncodingLabel"
        :recent-email-logs="recentEmailLogs"
        :pick-email-provider="pickEmailProvider"
        :pick-email-security-type="pickEmailSecurityType"
        :pick-email-encoding="pickEmailEncoding"
        :send-test-email-action="sendTestEmailAction"
        :open-email-logs="openEmailLogs"
        :email-status-text="emailStatusText"
      />

      <!-- 安全 -->
      <SecurityConfigPanel
        v-else-if="tab === 'security'"
        :security-draft="securityDraft"
        :can-edit="canEdit"
        :forbid-concurrent-login="forbidConcurrentLogin"
        :on-security-switch="onSecuritySwitch"
        :on-forbid-concurrent-change="onForbidConcurrentChange"
      />

      <!-- AI 助手 -->
      <AiConfigPanel
        v-else-if="tab === 'ai'"
        :ai-draft="aiDraft"
        :can-edit="canEdit"
        :answer-scope-options="answerScopeOptions"
        :quota-role-label="quotaRoleLabel"
        :pick-quota-role="pickQuotaRole"
        :add-quota-row="addQuotaRow"
        :remove-quota-row="removeQuotaRow"
      />
      </view>
    </scroll-view>

    <view v-if="canEdit && !loading" class="config-page-footer">
      <view v-if="isDirty" class="config-dirty config-dirty--footer">
        <text>有未保存的修改</text>
      </view>
      <view class="config-page-footer__actions">
        <button class="page-footer__btn page-footer__btn--ghost" @click="resetAll">重置</button>
        <button class="page-footer__btn" :loading="saving" @click="saveAll">保存全部</button>
      </view>
    </view>

    <!-- 支付测试弹窗 -->
    <view v-if="showPaymentModal" class="pay-modal" @click="closePaymentModal">
      <view class="pay-modal__card" @click.stop>
        <text class="pay-modal__title">测试支付</text>
        <text class="pay-modal__row">方式：{{ paymentResult.type === 'wechat' ? '微信支付' : '支付宝' }}</text>
        <text class="pay-modal__row">订单：{{ paymentResult.orderNo }}</text>
        <text class="pay-modal__row">金额：¥ 0.01</text>
        <view class="pay-modal__status-row">
          <text class="pay-modal__status-label">状态：</text>
          <StatusTag :label="orderStatusText(payOrderStatus)" :effect="orderStatusEffect(payOrderStatus)" />
        </view>
        <image v-if="paymentResult.qrcode" class="pay-modal__qr" :src="paymentResult.qrcode" mode="aspectFit" />
        <button class="config-test-btn" :loading="payStatusRefreshing" @click="pollPayOrderStatus(true)">刷新支付状态</button>
        <button
          v-if="canEdit && currentPayOrder?.refundable"
          class="pay-modal__refund"
          @click="openRefundFromTestModal"
        >
          发起退款
        </button>
        <button class="pay-modal__close" @click="closePaymentModal">关闭</button>
      </view>
    </view>

    <PaymentDetailSheet
      v-model:visible="showDetailSheet"
      :can-edit="canEdit"
      :loading="detailLoading"
      :order="detailOrder"
      :refunds="detailRefunds"
      :syncing-order-no="paySyncingOrderNo"
      :refund-action-loading-no="refundActionLoadingNo"
      @sync-order="syncPayOrderAction"
      @refund="openRefundModal"
      @sync-refund="handleSyncRefund"
      @retry-refund="handleRetryRefund"
    />

    <PaymentRefundSheet
      v-model:visible="showRefundSheet"
      v-model:refund-amount="refundForm.refundAmount"
      v-model:reason="refundForm.reason"
      :order="refundTargetOrder"
      :submitting="refundSubmitting"
      :amount-error="refundAmountError"
      :reason-error="refundReasonError"
      @fill-full="fillFullRefundAmount"
      @confirm="submitRefund"
    />

    <AppDialogHost />
  </view>
</template>

<script setup lang="ts">
import { ref, computed, watch, onMounted } from 'vue'
import { onPullDownRefresh, onShow } from '@dcloudio/uni-app'
import ModuleDarkHero from '@/shared/ui/layout/ModuleDarkHero.vue'
import SegmentTabs from '@/shared/ui/lists/SegmentTabs.vue'
import ListLoading from '@/shared/ui/lists/ListLoading.vue'
import PermissionBlock from '@/shared/ui/feedback/PermissionBlock.vue'
import AppDialogHost from '@/shared/ui/feedback/AppDialogHost.vue'
import StatusTag from '@/shared/ui/primitives/StatusTag.vue'
import {
  PaymentDetailSheet,
  PaymentRefundSheet,
  orderStatusEffect,
  orderStatusText,
} from '@/business/payment'
import SiteConfigPanel from '@/platform/config/settings/components/panels/system/SiteConfigPanel.vue'
import SessionConfigPanel from '@/platform/config/settings/components/panels/system/SessionConfigPanel.vue'
import FileConfigPanel from '@/platform/config/settings/components/panels/system/FileConfigPanel.vue'
import RateLimitConfigPanel from '@/platform/config/settings/components/panels/system/RateLimitConfigPanel.vue'
import AiConfigPanel from '@/platform/config/settings/components/panels/system/AiConfigPanel.vue'
import LoginConfigPanel from '@/platform/config/settings/components/panels/access/LoginConfigPanel.vue'
import RegisterConfigPanel from '@/platform/config/settings/components/panels/access/RegisterConfigPanel.vue'
import ThirdPartyConfigPanel from '@/platform/config/settings/components/panels/access/ThirdPartyConfigPanel.vue'
import SecurityConfigPanel from '@/platform/config/settings/components/panels/access/SecurityConfigPanel.vue'
import PaymentConfigPanel from '@/platform/config/settings/components/panels/integration/PaymentConfigPanel.vue'
import SmsConfigPanel from '@/platform/config/settings/components/panels/integration/SmsConfigPanel.vue'
import EmailConfigPanel from '@/platform/config/settings/components/panels/integration/EmailConfigPanel.vue'
import { useConfigEditor } from '@/platform/config/settings/composables/useConfigEditor'
import {
  ANSWER_SCOPE_OPTIONS as answerScopeOptions,
  EMAIL_ENCODING_OPTIONS as emailEncodingOptions,
  EMAIL_PROVIDER_OPTIONS as emailProviderOptions,
  EMAIL_SECURITY_OPTIONS as emailSecurityOptions,
  STORAGE_ENGINE_OPTIONS as storageEngineOptions,
  storageEngineLabel,
} from '@/platform/config/settings/constants/options'
import { useUnsavedLeaveGuard } from '@/shared/nav/guards/useUnsavedLeaveGuard'
import { useModulePermission } from '@/shared/session/permission/useModulePermission'
import type { EmailAdminConfig } from '@/platform/config/settings/types'
import { showActionSheet, showConfirm } from '@/shared/ui/feedback/composables/dialog'
import { consumePagePickerResult, clearPagePickerResult } from '@/shared/nav/picker/page-picker-result'
import { openUserPicker } from '@/platform/iam'

const { allowed, hasPerm } = useModulePermission('system:config:list')
const canEdit = computed(() => hasPerm('system:config:update'))

const tab = ref('site')
const tabs = [
  { key: 'site', label: '基础' },
  { key: 'session', label: '会话' },
  { key: 'file', label: '文件' },
  { key: 'rateLimit', label: '限流' },
  { key: 'login', label: '登录' },
  { key: 'register', label: '注册' },
  { key: 'thirdParty', label: '第三方' },
  { key: 'payment', label: '支付' },
  { key: 'sms', label: '短信' },
  { key: 'email', label: '邮件' },
  { key: 'security', label: '安全' },
  { key: 'ai', label: 'AI' },
]

const {
  loading, saving, smsTesting, emailTesting, testEmailTo, paymentTesting, platformMaxFileMb, isDirty, forbidConcurrentLogin,
  secretConfigured,
  siteDraft, sessionDraft, securityDraft, loginDraft, registerDraft, smsDraft, emailDraft,
  fileDraft, rateDraft, thirdDraft, paymentDraft, aiDraft, savedSnapshot,
  storageForm, storageEngine, storageActiveType, storageHealthy, storageSaving, storageTesting,
  testStorageConnection, saveStorageConfig,
  roleOptions, userOptions, testSmsPhone, testSmsTemplate, recentSmsLogs, recentEmailLogs,
  paymentRecords, currentPayOrder,
  showPaymentModal, payOrderStatus, payStatusRefreshing, paymentResult,
  captchaTypeOptions, providerOptions, smsTemplateOptions, alipaySignOptions, alipayGatewayOptions,
  smsStatusText, emailStatusText, load, saveAll, resetAll, loadRecentSmsLogs, openSmsLogs, loadRecentEmailLogs, openEmailLogs,
  sendTestSms, sendTestEmailAction, sendTestPayment, openPayRecords, openRefundFromTestModal, pollPayOrderStatus, closePaymentModal,
} = useConfigEditor()

const {
  recentPayOrders,
  recentLoading: recentPayLoading,
  paySyncingOrderNo,
  showRefundSheet,
  refundTargetOrder,
  refundSubmitting,
  refundForm,
  refundAmountError,
  refundReasonError,
  showDetailSheet,
  detailOrder,
  detailRefunds,
  detailLoading,
  refundActionLoadingNo,
  loadRecentPayOrders,
  syncPayOrderAction,
  openRefundModal,
  fillFullRefundAmount,
  submitRefund,
  openOrderDetail,
  handleSyncRefund,
  handleRetryRefund,
} = paymentRecords

const storageSelectedLabel = computed(() => storageEngineLabel(storageEngine.value))
const storageActiveLabel = computed(() => storageEngineLabel(storageActiveType.value))

function selectStorageEngine(type: typeof storageEngine.value) {
  storageEngine.value = type
}

useUnsavedLeaveGuard()

watch(tab, (t) => {
  if (t === 'payment') loadRecentPayOrders()
  if (t === 'sms') loadRecentSmsLogs()
  if (t === 'email') loadRecentEmailLogs()
})

const defaultRoleLabel = computed(() => {
  const role = roleOptions.value.find((r) => r.code === registerDraft.defaultRoleCode)
  return role ? `${role.name}（${role.code}）` : registerDraft.defaultRoleCode
})
const registerAuditorLabel = computed(() => {
  const ids = registerDraft.auditorUserIds || []
  if (!ids.length) return '默认超级管理员'
  const labels = ids.map((id) => {
    const user = userOptions.value.find((u) => Number(u.id) === Number(id))
    if (!user) return String(id)
    const name = user.nickname || user.username
    return user.deptName ? `${name}（${user.deptName}）` : name
  })
  if (labels.length <= 2) return labels.join('、')
  return `${labels.slice(0, 2).join('、')} 等${labels.length}人`
})
const providerLabel = computed(() =>
  providerOptions.find((o) => o.value === smsDraft.provider)?.label || smsDraft.provider,
)
const testTemplateLabel = computed(() =>
  smsTemplateOptions.find((o) => o.value === testSmsTemplate.value)?.label || testSmsTemplate.value,
)
const alipayGatewayLabel = computed(() =>
  alipayGatewayOptions.find((o) => o.value === paymentDraft.alipay.gatewayUrl)?.label || '自定义',
)

const emailProviderLabel = computed(() =>
  emailProviderOptions.find((o) => o.value === emailDraft.provider)?.label || emailDraft.provider || '自定义',
)
const emailSecurityLabel = computed(() =>
  emailSecurityOptions.find((o) => o.value === emailDraft.securityType)?.label || emailDraft.securityType || 'SSL',
)
const emailEncodingLabel = computed(() =>
  emailEncodingOptions.find((o) => o.value === emailDraft.encoding)?.label || emailDraft.encoding || 'UTF-8',
)

function onLoginSwitch(key: keyof typeof loginDraft, e: { detail: { value: boolean } }) {
  ;(loginDraft as Record<string, unknown>)[key] = e.detail.value
}
function onRegisterSwitch(key: keyof typeof registerDraft, e: { detail: { value: boolean } }) {
  ;(registerDraft as Record<string, unknown>)[key] = e.detail.value
}
function onSmsSwitch(key: keyof typeof smsDraft, e: { detail: { value: boolean } }) {
  ;(smsDraft as Record<string, unknown>)[key] = e.detail.value
}
function onSecuritySwitch(key: keyof typeof securityDraft, e: { detail: { value: boolean } }) {
  ;(securityDraft as Record<string, unknown>)[key] = e.detail.value
}
function onForbidConcurrentChange(e: { detail: { value: boolean } }) {
  forbidConcurrentLogin.value = e.detail.value
}
function onThirdSwitch(provider: 'wechat' | 'alipay' | 'github' | 'google', key: string, e: { detail: { value: boolean } }) {
  ;(thirdDraft[provider] as Record<string, unknown>)[key] = e.detail.value
}
function onPaySwitch(provider: 'wechatPay' | 'alipay', key: string, e: { detail: { value: boolean } }) {
  ;(paymentDraft[provider] as Record<string, unknown>)[key] = e.detail.value
}

async function pickFromOptions(itemList: string[], onPick: (index: number) => void) {
  try {
    const index = await showActionSheet({ items: itemList.map((label) => ({ label })) })
    onPick(index)
  } catch {
    // 用户取消
  }
}

function pickEmailProvider() {
  if (!canEdit.value) return
  pickFromOptions(emailProviderOptions.map((o) => o.label), (i) => {
    const item = emailProviderOptions[i]
    if (item) {
      emailDraft.provider = item.value as 'qq' | '163' | 'gmail' | 'custom'
      const saved = savedSnapshot.email as EmailAdminConfig | undefined
      // 如果切回当前数据库已保存绑定的服务商，恢复原保存的账号与授权码
      if (saved && item.value && item.value === saved.provider) {
        emailDraft.host = saved.host || 'smtp.qq.com'
        emailDraft.port = saved.port || 465
        emailDraft.securityType = saved.securityType || 'SSL'
        emailDraft.username = saved.username || ''
        emailDraft.password = saved.password || ''
        return
      }

      // 否则切到未绑定的新服务商，填充预设网络参数并清空账号与密码
      if (item.value === 'qq') {
        emailDraft.host = 'smtp.qq.com'
        emailDraft.port = 465
        emailDraft.securityType = 'SSL'
      } else if (item.value === '163') {
        emailDraft.host = 'smtp.163.com'
        emailDraft.port = 465
        emailDraft.securityType = 'SSL'
      } else if (item.value === 'gmail') {
        emailDraft.host = 'smtp.gmail.com'
        emailDraft.port = 587
        emailDraft.securityType = 'TLS'
      }

      emailDraft.username = ''
      emailDraft.password = ''
    }
  })
}

function pickEmailSecurityType() {
  if (!canEdit.value) return
  pickFromOptions(emailSecurityOptions.map((o) => o.label), (i) => {
    const item = emailSecurityOptions[i]
    if (item) emailDraft.securityType = item.value as EmailAdminConfig['securityType']
  })
}

function pickEmailEncoding() {
  if (!canEdit.value) return
  pickFromOptions(emailEncodingOptions.map((o) => o.label), (i) => {
    const item = emailEncodingOptions[i]
    if (item) emailDraft.encoding = item.value
  })
}

function pickDefaultRole() {
  if (!roleOptions.value.length) return
  pickFromOptions(roleOptions.value.map((r) => `${r.name}（${r.code}）`), (i) => {
    const role = roleOptions.value[i]
    if (role) registerDraft.defaultRoleCode = role.code
  })
}

/** 角色配额行：展示已选角色标签 */
function quotaRoleLabel(roleId: number) {
  const role = roleOptions.value.find((r) => r.id === roleId)
  return role ? `${role.name}（${role.code}）` : '请选择角色'
}

/** 选择角色：排除其它行已用角色，避免重复配置 */
function pickQuotaRole(idx: number) {
  if (!canEdit.value) return
  const used = new Set(
    aiDraft.roleTokenQuotas.filter((_, i) => i !== idx).map((q) => q.roleId),
  )
  const available = roleOptions.value.filter((r) => !used.has(r.id))
  if (!available.length) {
    uni.showToast({ title: '没有可选角色', icon: 'none' })
    return
  }
  pickFromOptions(available.map((r) => `${r.name}（${r.code}）`), (i) => {
    const role = available[i]
    if (role) aiDraft.roleTokenQuotas[idx].roleId = role.id
  })
}

function addQuotaRow() {
  if (!canEdit.value) return
  aiDraft.roleTokenQuotas.push({ roleId: 0, tokensDaily: 0 })
}

async function removeQuotaRow(idx: number) {
  if (!canEdit.value) return
  const { confirmed } = await showConfirm({
    title: '提示',
    content: '确定要删除该角色的 Token 配额规则吗？',
    confirmText: '确定',
    cancelText: '取消',
    tone: 'danger',
  })
  if (confirmed) {
    aiDraft.roleTokenQuotas.splice(idx, 1)
  }
}
function pickRegisterAuditors() {
  if (!canEdit.value || !registerDraft.enabled || !registerDraft.needAudit) return
  clearPagePickerResult()
  openUserPicker({
    multi: true,
    initialIds: registerDraft.auditorUserIds || [],
    allowEmpty: true,
    emptyLabel: '未选择',
    title: '选择审核人',
  })
}
function applyRegisterAuditorPick() {
  const result = consumePagePickerResult('user-multi')
  if (!result?.ids) return
  registerDraft.auditorUserIds = result.ids
}
function pickProvider() {
  pickFromOptions(providerOptions.map((o) => o.label), (i) => {
    const item = providerOptions[i]
    if (item) smsDraft.provider = item.value as typeof smsDraft.provider
  })
}
function pickTestTemplate() {
  pickFromOptions(smsTemplateOptions.map((o) => o.label), (i) => {
    const item = smsTemplateOptions[i]
    if (item) testSmsTemplate.value = item.value
  })
}
function pickAlipaySign() {
  pickFromOptions(alipaySignOptions.map((o) => o.label), (i) => {
    const item = alipaySignOptions[i]
    if (item) paymentDraft.alipay.signType = item.value
  })
}
function pickAlipayGateway() {
  pickFromOptions(alipayGatewayOptions.map((o) => o.label), (i) => {
    const item = alipayGatewayOptions[i]
    if (item) paymentDraft.alipay.gatewayUrl = item.value
  })
}

let hasShownOnce = false
onMounted(load)
onShow(() => {
  applyRegisterAuditorPick()
  if (hasShownOnce && tab.value === 'payment') {
    void loadRecentPayOrders()
  }
  hasShownOnce = true
})
onPullDownRefresh(async () => {
  await load()
  if (tab.value === 'payment') {
    await loadRecentPayOrders()
  }
  uni.stopPullDownRefresh()
})
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;
@use '@/platform/config/settings/styles/config-page.scss' as *;

@include settings-page-styles;
</style>
