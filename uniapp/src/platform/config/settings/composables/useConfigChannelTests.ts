import { onUnmounted, reactive, ref, watch, type ComputedRef } from 'vue'
import { ROUTES } from '@/shared/contracts/routes'
import {
  getRecentEmailLogs,
  getRecentSmsLogs,
  getSmsLogs,
  testEmail,
  testPayment,
  testSms,
} from '@/platform/config/settings/api'
import { getPayOrderStatus, type PayOrderRecord, type usePaymentRecords } from '@/business/payment'
import type { EmailLogRecord, SmsAdminConfig, SmsLogRecord } from '@/platform/config/settings/types'

interface UseConfigChannelTestsOptions {
  isDirty: ComputedRef<boolean>
  smsDraft: SmsAdminConfig
  paymentRecords: ReturnType<typeof usePaymentRecords>
}

/** 短信、邮件与支付测试通道及最近发送日志管理 */
export function useConfigChannelTests({
  isDirty,
  smsDraft,
  paymentRecords,
}: UseConfigChannelTestsOptions) {
  const smsTesting = ref(false)
  const testSmsPhone = ref('')
  const testSmsTemplate = ref('100001')
  const recentSmsLogs = ref<SmsLogRecord[]>([])
  const smsLogsExpanded = ref(false)
  const smsLogsLoading = ref(false)
  const smsLogsList = ref<SmsLogRecord[]>([])
  const smsLogsTotal = ref(0)
  const smsLogsPage = ref(1)
  const smsLogsPhone = ref('')
  const smsLogsStatus = ref<number | null>(null)

  const emailTesting = ref(false)
  const testEmailTo = ref('')
  const recentEmailLogs = ref<EmailLogRecord[]>([])

  const paymentTesting = ref(false)
  const showPaymentModal = ref(false)
  const payOrderStatus = ref('PENDING')
  const payStatusRefreshing = ref(false)
  const currentPayOrder = ref<PayOrderRecord | null>(null)
  const paymentResult = reactive({
    type: '' as 'wechat' | 'alipay' | '',
    orderNo: '',
    qrcode: '',
    payUrl: '',
  })
  let payPollTimer: ReturnType<typeof setInterval> | null = null

  function channelStatusText(status?: number) {
    if (status === 1) return '成功'
    if (status === 2) return '失败'
    return '发送中'
  }

  async function loadRecentSmsLogs() {
    try {
      const res = await getRecentSmsLogs(5)
      recentSmsLogs.value = res.data || []
    } catch {
      recentSmsLogs.value = []
    }
  }

  async function loadSmsLogs(append = false) {
    smsLogsLoading.value = true
    try {
      const res = await getSmsLogs({
        page: smsLogsPage.value,
        size: 10,
        phone: smsLogsPhone.value.trim() || undefined,
        status: smsLogsStatus.value,
      })
      const rows = res.data?.list || []
      smsLogsList.value = append ? [...smsLogsList.value, ...rows] : rows
      smsLogsTotal.value = res.data?.total || 0
    } finally {
      smsLogsLoading.value = false
    }
  }

  async function openSmsLogs() {
    uni.navigateTo({ url: ROUTES.CONFIG.SMS_LOGS })
  }

  async function sendTestSms() {
    if (isDirty.value) {
      uni.showToast({ title: '请先保存短信配置', icon: 'none' })
      return
    }
    const phone = testSmsPhone.value.trim()
    if (!/^1\d{10}$/.test(phone)) {
      uni.showToast({ title: '请输入 11 位手机号', icon: 'none' })
      return
    }
    smsTesting.value = true
    try {
      const templateCode = smsDraft.provider === 'aliyunAuth' ? testSmsTemplate.value : undefined
      await testSms(phone, templateCode)
      uni.showToast({ title: '测试短信已发送', icon: 'success' })
      await loadRecentSmsLogs()
    } finally {
      smsTesting.value = false
    }
  }

  async function loadRecentEmailLogs() {
    try {
      const res = await getRecentEmailLogs(5)
      recentEmailLogs.value = res.data || []
    } catch {
      recentEmailLogs.value = []
    }
  }

  async function openEmailLogs() {
    uni.navigateTo({ url: ROUTES.CONFIG.EMAIL_LOGS })
  }

  async function sendTestEmailAction() {
    if (isDirty.value) {
      uni.showToast({ title: '请先保存邮件配置', icon: 'none' })
      return
    }
    const toEmail = testEmailTo.value.trim()
    if (!toEmail || !toEmail.includes('@')) {
      uni.showToast({ title: '请输入正确的接收邮箱', icon: 'none' })
      return
    }
    emailTesting.value = true
    try {
      await testEmail(toEmail)
      uni.showToast({ title: '测试邮件已发送，请查收', icon: 'success' })
      await loadRecentEmailLogs()
    } finally {
      emailTesting.value = false
    }
  }

  function stopPayPolling() {
    if (payPollTimer) {
      clearInterval(payPollTimer)
      payPollTimer = null
    }
  }

  async function pollPayOrderStatus(manual = false) {
    if (!paymentResult.orderNo) return
    if (manual) payStatusRefreshing.value = true
    try {
      const res = await getPayOrderStatus(paymentResult.orderNo)
      const record = res.data
      if (record) {
        currentPayOrder.value = record
        payOrderStatus.value = record.status || 'PENDING'
      } else {
        payOrderStatus.value = 'PENDING'
      }
      if (payOrderStatus.value !== 'PENDING') {
        stopPayPolling()
        void paymentRecords.loadRecentPayOrders()
        if (payOrderStatus.value === 'PAID') {
          uni.showToast({ title: '支付成功', icon: 'success' })
        }
      } else if (manual) {
        uni.showToast({ title: '尚未支付成功', icon: 'none' })
      }
    } finally {
      payStatusRefreshing.value = false
    }
  }

  watch(showPaymentModal, (visible) => {
    stopPayPolling()
    if (visible) {
      payOrderStatus.value = 'PENDING'
      pollPayOrderStatus()
      payPollTimer = setInterval(() => pollPayOrderStatus(), 2000)
    }
  })

  onUnmounted(stopPayPolling)

  async function sendTestPayment(type: 'wechat' | 'alipay') {
    if (isDirty.value) {
      uni.showToast({ title: '请先保存支付配置', icon: 'none' })
      return
    }
    paymentTesting.value = true
    try {
      const res = await testPayment(type)
      paymentResult.type = type
      paymentResult.orderNo = res.data?.orderNo || ''
      paymentResult.qrcode = res.data?.qrcode || ''
      paymentResult.payUrl = res.data?.payUrl || ''
      currentPayOrder.value = {
        orderNo: paymentResult.orderNo,
        payType: type,
        status: 'PENDING',
        amount: '0.01',
        amountCents: 1,
        refundedCents: 0,
        refundableCents: 1,
        refundable: false,
      }
      showPaymentModal.value = true
      void paymentRecords.loadRecentPayOrders()
    } finally {
      paymentTesting.value = false
    }
  }

  function openPayRecords() {
    uni.navigateTo({ url: ROUTES.PAYMENT.RECORDS })
  }

  function openRefundFromTestModal() {
    if (!currentPayOrder.value) return
    showPaymentModal.value = false
    paymentRecords.openRefundModal(currentPayOrder.value)
  }

  function closePaymentModal() {
    showPaymentModal.value = false
  }

  return {
    smsTesting,
    emailTesting,
    testEmailTo,
    paymentTesting,
    testSmsPhone,
    testSmsTemplate,
    recentSmsLogs,
    recentEmailLogs,
    currentPayOrder,
    smsLogsExpanded,
    smsLogsLoading,
    smsLogsList,
    smsLogsTotal,
    smsLogsPage,
    smsLogsPhone,
    smsLogsStatus,
    showPaymentModal,
    payOrderStatus,
    payStatusRefreshing,
    paymentResult,
    smsStatusText: channelStatusText,
    emailStatusText: channelStatusText,
    loadRecentSmsLogs,
    loadSmsLogs,
    openSmsLogs,
    loadRecentEmailLogs,
    openEmailLogs,
    sendTestSms,
    sendTestEmailAction,
    sendTestPayment,
    openPayRecords,
    openRefundFromTestModal,
    pollPayOrderStatus,
    closePaymentModal,
  }
}
