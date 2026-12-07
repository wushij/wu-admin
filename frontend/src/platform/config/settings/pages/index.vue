<template>
  <div class="app-container module-page config-page">
    <PageHeader
      title="系统配置"
      description="平台运行参数集中维护，修改后请点击底部「保存全部」生效"
      :icon="MODULE_PAGE_ICON.config"
      :stats="[{ label: '配置分组', value: configTabCount }]"
    />

    <el-card v-loading="loading">
      <template #header>
        <div class="card-header">
          <span>配置详情</span>
          <span v-if="isDirty" class="dirty-hint">有未保存的修改</span>
        </div>
      </template>

      <el-tabs v-model="activeTab">
        <el-tab-pane label="基础信息" name="site">
          <SiteConfigTab :draft="draft.site" :can-edit="canEdit" />
        </el-tab-pane>
        <el-tab-pane label="会话令牌" name="session">
          <SessionConfigTab :draft="draft.session" :can-edit="canEdit" />
        </el-tab-pane>
        <el-tab-pane label="文件存储" name="file">
          <FileConfigTab
            :draft="draft.file"
            :can-edit="canEdit"
            :platform-max-file-mb="platformMaxFileMb"
            :secret-configured="secretConfigured"
            @storage-loaded="syncFileSnapshot"
          />
        </el-tab-pane>
        <el-tab-pane label="接口限流" name="rateLimit">
          <RateLimitConfigTab :draft="draft.rateLimit" :can-edit="canEdit" />
        </el-tab-pane>
        <el-tab-pane label="登录认证" name="login">
          <LoginConfigTab :draft="draft.login" :can-edit="canEdit" :sms-enabled="draft.sms.enabled" :email-enabled="draft.email.enabled" />
        </el-tab-pane>
        <el-tab-pane label="注册认证" name="register">
          <RegisterConfigTab :draft="draft.register" :can-edit="canEdit" :role-options="roleOptions" :user-options="userOptions" />
        </el-tab-pane>
        <el-tab-pane label="第三方配置" name="thirdParty">
          <ThirdPartyConfigTab v-model:draft="draft.thirdParty" :can-edit="canEdit" :secret-configured="secretConfigured" />
        </el-tab-pane>
        <el-tab-pane label="支付配置" name="payment">
          <PaymentConfigTab
            v-model:draft="draft.payment" :can-edit="canEdit" :payment-testing="paymentTesting"
            :secret-configured="secretConfigured"
            :default-wechat-notify-url="defaultWechatNotifyUrl" :default-alipay-notify-url="defaultAlipayNotifyUrl"
            :recent-pay-orders="recentPayOrders"
            :recent-loading="recentPayLoading"
            :syncing-order-no="syncingOrderNo"
            :order-status-text="orderStatusText"
            :order-status-tag-type="orderStatusTagType"
            :format-money="formatMoney"
            @test-payment="handleTestPayment"
            @refresh-recent="loadRecentPayOrders"
            @show-all-pay-orders="handleShowAllPayOrders"
            @sync-order="handleSyncOrder"
            @refund-order="openRefundModal"
            @view-detail="openOrderDetail"
          />
        </el-tab-pane>
        <el-tab-pane label="短信配置" name="sms">
          <SmsConfigTab
            :draft="draft.sms" :can-edit="canEdit"
            :secret-configured="secretConfigured"
            :sms-testing="smsTesting"
            v-model:test-sms-phone="testSmsPhone"
            v-model:test-sms-template="testSmsTemplate"
            :recent-sms-logs="recentSmsLogs" :sms-status-text="smsStatusText" :sms-status-tag-type="smsStatusTagType"
            @test-sms="handleTestSms" @show-all-sms-logs="handleShowAllSmsLogs"
            @delete-sms-log="handleDeleteSmsLog"
          />
        </el-tab-pane>
        <el-tab-pane label="邮件配置" name="email">
          <EmailConfigTab
            :draft="draft.email" :saved-email="savedSnapshot.email" :can-edit="canEdit"
            :secret-configured="secretConfigured"
            :email-testing="emailTesting"
            :recent-email-logs="recentEmailLogs"
            :email-status-text="emailStatusText"
            :email-status-tag-type="emailStatusTagType"
            @test-email="handleTestEmail"
            @show-all-email-logs="handleShowAllEmailLogs"
            @delete-email-log="handleDeleteEmailLog"
          />
        </el-tab-pane>
        <el-tab-pane label="安全配置" name="security">
          <SecurityConfigTab :draft="draft.security" :can-edit="canEdit" v-model:forbid-concurrent-login="forbidConcurrentLogin" />
        </el-tab-pane>
        <el-tab-pane label="AI 助手" name="ai">
          <AiConfigTab v-model:draft="draft.ai" :can-edit="canEdit" :role-options="roleOptions" />
        </el-tab-pane>
      </el-tabs>

      <div v-if="canEdit" class="footer-actions">
        <el-button @click="handleReset">重置</el-button>
        <el-button type="primary" :loading="saving" @click="handleSave">保存全部</el-button>
      </div>
    </el-card>

    <!-- 测试支付弹窗 -->
    <el-dialog v-model="showPaymentModal" title="测试支付" width="420px" :lock-scroll="false" @closed="stopPayPolling">
      <div class="payment-test-modal">
        <div class="payment-info">
          <p>支付方式：{{ paymentResult.type === 'wechat' ? '微信支付' : '支付宝' }}</p>
          <p>订单号：{{ paymentResult.orderNo }}</p>
          <p>金额：<span class="amount motion-tabular">¥ 0.01</span></p>
          <p>
            支付状态：
            <el-tag :type="orderStatusTagType(payOrderStatus)" size="small" round>
              {{ orderStatusText(payOrderStatus) }}
            </el-tag>
          </p>
        </div>
        <div v-if="paymentResult.qrcode" class="qrcode-container">
          <img :src="paymentResult.qrcode" alt="支付二维码" class="qrcode-img" />
          <p class="qrcode-tip">请使用{{ paymentResult.type === 'wechat' ? '微信' : '支付宝' }}扫码支付</p>
        </div>
        <div class="payment-actions">
          <el-button :loading="payStatusRefreshing" @click="pollPayOrderStatus(true)">刷新支付状态</el-button>
          <el-button
            v-if="canEdit && currentPayOrder?.refundable"
            type="danger"
            plain
            @click="openRefundFromTestModal"
          >
            发起退款
          </el-button>
        </div>
      </div>
    </el-dialog>

    <!-- 支付与退款记录弹窗 -->
    <PaymentRecordsDialog
      v-model:visible="showPayRecordsModal"
      v-model:pagination="payRecordsPagination"
      v-model:search="payRecordsSearch"
      :can-edit="canEdit"
      :loading="payRecordsLoading"
      :data="payRecordsData"
      :syncing-order-no="syncingOrderNo"
      :pay-channel-text="payChannelText"
      :order-status-text="orderStatusText"
      :order-status-tag-type="orderStatusTagType"
      :format-money="formatMoney"
      @opened="loadPayOrderPage"
      @search="handleSearchPayOrders"
      @reset="handleResetPayOrdersSearch"
      @refresh="loadPayOrderPage"
      @page-change="loadPayOrderPage"
      @size-change="handlePayOrdersSizeChange"
      @sync="handleSyncOrder"
      @refund="openRefundModal"
      @detail="openOrderDetail"
    />

    <!-- 原路退款弹窗 -->
    <PaymentRefundDialog
      v-model:visible="showRefundDialog"
      v-model:form="refundForm"
      :order="refundTargetOrder"
      :submitting="refundSubmitting"
      :pay-channel-text="payChannelText"
      :format-money="formatMoney"
      @confirm="submitRefund"
    />

    <!-- 订单与退款明细弹窗 -->
    <PaymentDetailDialog
      v-model:visible="showDetailDialog"
      :can-edit="canEdit"
      :loading="detailLoading"
      :order="detailOrder"
      :refunds="detailRefunds"
      :syncing-order-no="syncingOrderNo"
      :refund-action-loading-no="refundActionLoadingNo"
      :pay-channel-text="payChannelText"
      :order-status-text="orderStatusText"
      :order-status-tag-type="orderStatusTagType"
      :refund-status-text="refundStatusText"
      :refund-status-tag-type="refundStatusTagType"
      :format-money="formatMoney"
      @sync-order="handleSyncOrder"
      @refund="openRefundModal"
      @sync-refund="handleSyncRefund"
      @retry-refund="handleRetryRefund"
    />

    <!-- 短信记录弹窗 -->
    <el-dialog v-model="showSmsLogsModal" title="短信发送记录" width="920px" :lock-scroll="false" @opened="loadSmsLogs">
      <div class="sms-logs-toolbar">
        <el-input v-model="smsLogsSearch.phone" placeholder="手机号" clearable style="width: 170px" @keyup.enter="handleSearchSmsLogs" />
        <el-select v-model="smsLogsSearch.status" placeholder="发送状态" clearable style="width: 110px">
          <el-option label="成功" :value="1" /><el-option label="失败" :value="2" /><el-option label="发送中" :value="0" />
        </el-select>
        <el-button type="primary" @click="handleSearchSmsLogs">搜索</el-button>
        <el-button @click="handleResetSmsLogsSearch">重置</el-button>
        <div style="flex: 1" />
        <el-button type="danger" plain :disabled="!selectedSmsLogIds.length" @click="handleBatchDeleteSmsLogs">
          批量删除 {{ selectedSmsLogIds.length ? `(${selectedSmsLogIds.length})` : '' }}
        </el-button>
        <el-button type="danger" plain @click="handleCleanSmsLogs">清空记录</el-button>
      </div>
      <el-table v-loading="smsLogsLoading" :data="smsLogsData" size="small" stripe max-height="420" @selection-change="handleSmsSelectionChange">
        <el-table-column type="selection" width="45" align="center" />
        <el-table-column prop="phone" label="手机号" width="118" />
        <el-table-column prop="content" label="验证码" width="88" />
        <el-table-column prop="provider" label="服务商" width="88" />
        <el-table-column label="状态" width="76">
          <template #default="{ row }">
            <el-tag :type="smsStatusTagType(row.status)" size="small">{{ smsStatusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="resultMsg" label="结果信息" min-width="130" show-overflow-tooltip />
        <el-table-column prop="createTime" label="发送时间" width="156" />
        <el-table-column label="操作" width="76" fixed="right">
          <template #default="{ row }">
            <el-button type="danger" plain size="small" @click="handleDeleteSmsLog(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="sms-logs-pagination">
        <el-pagination
          v-model:current-page="smsLogsPagination.page" v-model:page-size="smsLogsPagination.size"
          :total="smsLogsPagination.total" :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next" background
          @current-change="loadSmsLogs" @size-change="handleSmsLogsSizeChange"
        />
      </div>
    </el-dialog>

    <!-- 邮件记录弹窗 -->
    <el-dialog v-model="showEmailLogsModal" title="邮件发送记录" width="940px" :lock-scroll="false" @opened="loadEmailLogs">
      <div class="sms-logs-toolbar">
        <el-input v-model="emailLogsSearch.email" placeholder="接收邮箱" clearable style="width: 190px" @keyup.enter="handleSearchEmailLogs" />
        <el-select v-model="emailLogsSearch.status" placeholder="发送状态" clearable style="width: 110px">
          <el-option label="成功" :value="1" /><el-option label="失败" :value="2" />
        </el-select>
        <el-button type="primary" @click="handleSearchEmailLogs">搜索</el-button>
        <el-button @click="handleResetEmailLogsSearch">重置</el-button>
        <div style="flex: 1" />
        <el-button type="danger" plain :disabled="!selectedEmailLogIds.length" @click="handleBatchDeleteEmailLogs">
          批量删除 {{ selectedEmailLogIds.length ? `(${selectedEmailLogIds.length})` : '' }}
        </el-button>
        <el-button type="danger" plain @click="handleCleanEmailLogs">清空记录</el-button>
      </div>
      <el-table v-loading="emailLogsLoading" :data="emailLogsData" size="small" stripe max-height="420" @selection-change="handleEmailSelectionChange">
        <el-table-column type="selection" width="45" align="center" />
        <el-table-column prop="email" label="接收邮箱" width="170" show-overflow-tooltip />
        <el-table-column prop="subject" label="邮件主题" min-width="140" show-overflow-tooltip />
        <el-table-column prop="content" label="验证码/摘要" width="100" show-overflow-tooltip />
        <el-table-column label="状态" width="76">
          <template #default="{ row }">
            <el-tag :type="emailStatusTagType(row.status)" size="small">{{ emailStatusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="resultMsg" label="结果明细" min-width="130" show-overflow-tooltip />
        <el-table-column prop="createTime" label="发送时间" width="156" />
        <el-table-column label="操作" width="76" fixed="right">
          <template #default="{ row }">
            <el-button type="danger" plain size="small" @click="handleDeleteEmailLog(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="sms-logs-pagination">
        <el-pagination
          v-model:current-page="emailLogsPagination.page" v-model:page-size="emailLogsPagination.size"
          :total="emailLogsPagination.total" :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next" background
          @current-change="loadEmailLogs" @size-change="handleEmailLogsSizeChange"
        />
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, watch, onMounted } from 'vue'
import PageHeader from '@/shared/ui/primitives/PageHeader.vue'
import { MODULE_PAGE_ICON } from '@/shared/ui/icons/module-page-icons'

const configTabCount = 12
import SiteConfigTab from '../components/tabs/SiteConfigTab.vue'
import SessionConfigTab from '../components/tabs/SessionConfigTab.vue'
import FileConfigTab from '../components/tabs/FileConfigTab.vue'
import RateLimitConfigTab from '../components/tabs/RateLimitConfigTab.vue'
import LoginConfigTab from '../components/tabs/LoginConfigTab.vue'
import RegisterConfigTab from '../components/tabs/RegisterConfigTab.vue'
import ThirdPartyConfigTab from '../components/tabs/ThirdPartyConfigTab.vue'
import PaymentConfigTab from '../components/tabs/PaymentConfigTab.vue'
// 唯一 platform → business 例外：settings 组合展示支付交易/退款弹窗（只走 payment 公开出口）
import {
  PaymentRecordsDialog,
  PaymentRefundDialog,
  PaymentDetailDialog,
  usePaymentRecords,
} from '@/business/payment'
import SmsConfigTab from '../components/tabs/SmsConfigTab.vue'
import EmailConfigTab from '../components/tabs/EmailConfigTab.vue'
import SecurityConfigTab from '../components/tabs/SecurityConfigTab.vue'
import AiConfigTab from '../components/tabs/AiConfigTab.vue'
import { useConfigDraft } from '../composables/useConfigDraft'
import { usePaymentTest } from '../composables/usePaymentTest'
import { useSmsTest } from '../composables/useSmsTest'
import { useEmailTest } from '../composables/useEmailTest'

const {
  canEdit, activeTab, loading, saving, roleOptions, userOptions, platformMaxFileMb,
  draft, savedSnapshot, isDirty, forbidConcurrentLogin, secretConfigured,
  syncFileSnapshot, loadAll, handleReset, handleSave,
} = useConfigDraft()

const defaultWechatNotifyUrl = computed(() => `${window.location.origin}/api/pay/notify/wechat`)
const defaultAlipayNotifyUrl = computed(() => `${window.location.origin}/api/pay/notify/alipay`)

const {
  recentPayOrders,
  recentLoading: recentPayLoading,
  syncingOrderNo,
  showPayRecordsModal,
  payRecordsLoading,
  payRecordsData,
  payRecordsPagination,
  payRecordsSearch,
  showRefundDialog,
  refundTargetOrder,
  refundSubmitting,
  refundForm,
  showDetailDialog,
  detailOrder,
  detailRefunds,
  detailLoading,
  refundActionLoadingNo,
  payChannelText,
  orderStatusText,
  orderStatusTagType,
  refundStatusText,
  refundStatusTagType,
  formatMoney,
  loadRecentPayOrders,
  handleShowAllPayOrders,
  loadPayOrderPage,
  handleSearchPayOrders,
  handleResetPayOrdersSearch,
  handlePayOrdersSizeChange,
  handleSyncOrder,
  openRefundModal,
  submitRefund,
  openOrderDetail,
  handleSyncRefund,
  handleRetryRefund,
} = usePaymentRecords()

const {
  paymentTesting, showPaymentModal, payOrderStatus, payStatusRefreshing,
  currentPayOrder, paymentResult, stopPayPolling, pollPayOrderStatus, handleTestPayment,
} = usePaymentTest(() => isDirty.value, loadRecentPayOrders)

function openRefundFromTestModal() {
  if (!currentPayOrder.value) return
  showPaymentModal.value = false
  openRefundModal(currentPayOrder.value)
}

const {
  smsTesting, testSmsPhone, testSmsTemplate, recentSmsLogs,
  showSmsLogsModal, smsLogsLoading, smsLogsData, smsLogsPagination, smsLogsSearch,
  smsStatusText, smsStatusTagType,
  loadRecentSmsLogs, handleTestSms, handleShowAllSmsLogs,
  loadSmsLogs, handleSearchSmsLogs, handleResetSmsLogsSearch, handleSmsLogsSizeChange,
  syncTemplateFromConfig,
  selectedSmsLogIds, handleSmsSelectionChange, handleDeleteSmsLog, handleBatchDeleteSmsLogs, handleCleanSmsLogs,
} = useSmsTest(() => isDirty.value, () => draft.sms.provider)

const {
  emailTesting, recentEmailLogs, showEmailLogsModal, emailLogsLoading, emailLogsData, emailLogsPagination, emailLogsSearch,
  emailStatusText, emailStatusTagType, loadRecentEmailLogs, handleTestEmail, handleShowAllEmailLogs, loadEmailLogs,
  handleSearchEmailLogs, handleResetEmailLogsSearch, handleEmailLogsSizeChange,
  selectedEmailLogIds, handleEmailSelectionChange, handleDeleteEmailLog, handleBatchDeleteEmailLogs, handleCleanEmailLogs,
} = useEmailTest(() => isDirty.value)

watch(activeTab, (tab) => {
  if (tab === 'payment') {
    loadRecentPayOrders()
  } else if (tab === 'sms') {
    loadRecentSmsLogs()
    syncTemplateFromConfig(draft.sms.templateVerifyCode)
  } else if (tab === 'email') {
    loadRecentEmailLogs()
  }
})

onMounted(() => {
  loadAll()
  if (activeTab.value === 'payment') loadRecentPayOrders()
  if (activeTab.value === 'sms') loadRecentSmsLogs()
  if (activeTab.value === 'email') loadRecentEmailLogs()
})
</script>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
}

.dirty-hint {
  padding: 2px 10px;
  border-radius: var(--radius-pill);
  font-size: var(--text-caption);
  font-weight: 600;
  color: var(--color-warning);
  background: var(--color-warning-soft);
  border: 1px solid var(--color-warning-border);
}

.footer-actions {
  margin-top: var(--space-5);
  padding-top: var(--space-4);
  border-top: 1px solid var(--color-border-subtle);
  display: flex;
  gap: var(--space-2);
}

.payment-test-modal {
  text-align: center;
}

.payment-test-modal .payment-info {
  margin-bottom: var(--space-5);
  text-align: left;
  padding: var(--space-4);
  background: var(--color-bg-subtle);
  border: 1px solid var(--color-border-subtle);
  border-radius: var(--radius-md);
}

.payment-test-modal .payment-info p {
  margin: 8px 0;
  color: var(--color-text-primary);
}

.payment-test-modal .amount {
  font-size: 24px;
  font-weight: 600;
  color: var(--color-danger);
}

.payment-test-modal .qrcode-container {
  padding: var(--space-4);
  background: #ffffff;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  display: inline-block;
}

.payment-test-modal .qrcode-img {
  width: 200px;
  height: 200px;
}

.payment-test-modal .qrcode-tip {
  margin-top: var(--space-3);
  color: var(--color-text-secondary);
  font-size: var(--text-body);
}

.payment-test-modal .payment-actions {
  margin-top: var(--space-5);
  display: flex;
  justify-content: center;
  gap: var(--space-2);
}

.sms-logs-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-2);
  margin-bottom: var(--space-3);
}

.sms-logs-pagination {
  display: flex;
  justify-content: flex-start;
  margin-top: var(--space-3);
}
</style>

<style src="../styles/config-shared.css"></style>
