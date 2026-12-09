import { ref, reactive } from 'vue'
import { ElMessage } from 'element-plus'
import {
  getRecentPayOrders,
  getPayOrderPage,
  getPayOrderStatus,
  syncPayOrder,
  refundPayOrder,
  getOrderRefunds,
  syncPayRefund,
  retryPayRefund,
} from '../api'
import { getErrorMessage, isErrorToastShown } from '@/shared/http/axiosError'
import type { PayOrderRecord, PayRefundRecord } from '../types'

export function usePaymentRecords() {
  const recentPayOrders = ref<PayOrderRecord[]>([])
  const recentLoading = ref(false)
  const syncingOrderNo = ref('')

  const showPayRecordsModal = ref(false)
  const payRecordsLoading = ref(false)
  const payRecordsData = ref<PayOrderRecord[]>([])
  const payRecordsPagination = reactive({ page: 1, size: 10, total: 0 })
  const payRecordsSearch = reactive({
    orderNo: '',
    payType: '',
    status: '',
  })

  const showRefundDialog = ref(false)
  const refundTargetOrder = ref<PayOrderRecord | null>(null)
  const refundSubmitting = ref(false)
  const refundForm = reactive({
    refundAmount: '0.01',
    reason: '',
  })

  const showDetailDialog = ref(false)
  const detailOrder = ref<PayOrderRecord | null>(null)
  const detailRefunds = ref<PayRefundRecord[]>([])
  const detailLoading = ref(false)
  const refundActionLoadingNo = ref('')

  function payChannelText(payType?: string) {
    if (payType === 'wechat') return '微信支付'
    if (payType === 'alipay') return '支付宝'
    return payType || '-'
  }

  function orderStatusText(status?: string) {
    switch (status) {
      case 'PENDING': return '待支付'
      case 'PAID': return '已支付'
      case 'REFUNDING': return '退款中'
      case 'PARTIAL_REFUNDED': return '部分退款'
      case 'REFUNDED': return '已退款'
      case 'CLOSED': return '已关闭'
      default: return status || '-'
    }
  }

  function orderStatusTagType(status?: string): 'success' | 'warning' | 'danger' | 'info' | 'primary' {
    switch (status) {
      case 'PAID': return 'success'
      case 'PENDING': return 'warning'
      case 'REFUNDING': return 'primary'
      case 'PARTIAL_REFUNDED': return 'warning'
      case 'REFUNDED': return 'info'
      case 'CLOSED': return 'info'
      default: return 'info'
    }
  }

  function refundStatusText(status?: string) {
    switch (status) {
      case 'PROCESSING': return '退款中'
      case 'SUCCESS': return '退款成功'
      case 'FAILED': return '退款失败'
      case 'CLOSED': return '已关闭'
      case 'ABNORMAL': return '退款异常'
      default: return status || '-'
    }
  }

  function refundStatusTagType(status?: string): 'success' | 'warning' | 'danger' | 'info' | 'primary' {
    switch (status) {
      case 'SUCCESS': return 'success'
      case 'PROCESSING': return 'primary'
      case 'FAILED':
      case 'ABNORMAL': return 'danger'
      case 'CLOSED': return 'info'
      default: return 'info'
    }
  }

  function parseYuanToCents(amountStr: string): number {
    const [intPart, fracPart = ''] = amountStr.split('.')
    return Number(intPart) * 100 + Number(fracPart.padEnd(2, '0'))
  }

  function formatMoney(amount?: string, cents?: number) {
    if (amount && amount.trim()) return amount
    if (typeof cents === 'number' && Number.isFinite(cents)) {
      return (cents / 100).toFixed(2)
    }
    return '0.00'
  }

  async function loadRecentPayOrders() {
    recentLoading.value = true
    try {
      const res = await getRecentPayOrders(5)
      recentPayOrders.value = res.data || []
    } catch {
      recentPayOrders.value = []
    } finally {
      recentLoading.value = false
    }
  }

  function handleShowAllPayOrders() {
    showPayRecordsModal.value = true
    payRecordsPagination.page = 1
  }

  async function loadPayOrderPage() {
    payRecordsLoading.value = true
    try {
      const res = await getPayOrderPage({
        page: payRecordsPagination.page,
        size: payRecordsPagination.size,
        orderNo: payRecordsSearch.orderNo.trim() || undefined,
        payType: payRecordsSearch.payType || undefined,
        status: payRecordsSearch.status || undefined,
      })
      payRecordsData.value = res.data?.list || []
      payRecordsPagination.total = res.data?.total || 0
    } catch (e) {
      if (!isErrorToastShown(e)) {
        ElMessage.error(getErrorMessage(e) || '加载支付记录失败')
      }
    } finally {
      payRecordsLoading.value = false
    }
  }

  function handleSearchPayOrders() {
    payRecordsPagination.page = 1
    loadPayOrderPage()
  }

  function handleResetPayOrdersSearch() {
    payRecordsSearch.orderNo = ''
    payRecordsSearch.payType = ''
    payRecordsSearch.status = ''
    payRecordsPagination.page = 1
    loadPayOrderPage()
  }

  function handlePayOrdersSizeChange() {
    payRecordsPagination.page = 1
    loadPayOrderPage()
  }

  async function refreshAllLists() {
    const tasks: Promise<unknown>[] = [loadRecentPayOrders()]
    if (showPayRecordsModal.value) {
      tasks.push(loadPayOrderPage())
    }
    await Promise.all(tasks)
  }

  async function handleSyncOrder(order: PayOrderRecord) {
    if (!order?.orderNo) return
    syncingOrderNo.value = order.orderNo
    try {
      const res = await syncPayOrder(order.orderNo)
      const latest = res.data
      if (latest && detailOrder.value?.orderNo === latest.orderNo) {
        detailOrder.value = latest
      }
      await refreshAllLists()
      if (latest?.status === 'PAID') {
        ElMessage.success('订单状态已同步为已支付')
      } else if (latest?.status === 'REFUNDED' || latest?.status === 'PARTIAL_REFUNDED') {
        ElMessage.success('退款状态已同步更新')
      } else {
        ElMessage.info(`当前订单状态：${orderStatusText(latest?.status)}`)
      }
    } catch (e) {
      if (!isErrorToastShown(e)) {
        ElMessage.error(getErrorMessage(e) || '同步订单状态失败')
      }
    } finally {
      syncingOrderNo.value = ''
    }
  }

  function openRefundModal(order: PayOrderRecord) {
    if (!order) return
    refundTargetOrder.value = order
    const maxYuan = formatMoney(order.refundableAmount, order.refundableCents ?? order.amountCents ?? 1)
    refundForm.refundAmount = maxYuan
    refundForm.reason = '测试订单原路退款'
    showRefundDialog.value = true
  }

  async function submitRefund() {
    const order = refundTargetOrder.value
    if (!order) return

    const amountStr = refundForm.refundAmount.trim()
    if (!/^\d+(\.\d{1,2})?$/.test(amountStr) || Number(amountStr) <= 0) {
      ElMessage.warning('请输入大于 0 的合法金额（最多两位小数）')
      return
    }
    const maxCents = order.refundableCents ?? order.amountCents ?? 0
    const reqCents = parseYuanToCents(amountStr)
    if (reqCents <= 0) {
      ElMessage.warning('退款金额必须大于 0')
      return
    }
    if (maxCents > 0 && reqCents > maxCents) {
      ElMessage.warning(`退款金额不能超过当前可退金额 ¥${(maxCents / 100).toFixed(2)}`)
      return
    }
    const reason = refundForm.reason.trim()
    if (reason && reason.length < 2) {
      ElMessage.warning('退款原因至少需要 2 个字符')
      return
    }

    refundSubmitting.value = true
    try {
      const res = await refundPayOrder(order.orderNo, {
        refundAmount: amountStr,
        reason: reason || undefined,
      })
      showRefundDialog.value = false
      const refund = res.data
      if (refund?.status === 'SUCCESS') {
        ElMessage.success('原路退款成功')
      } else {
        ElMessage.info('退款申请已提交支付通道处理中，请稍后同步进度')
      }
      await refreshAllLists()
      if (showDetailDialog.value && detailOrder.value?.orderNo === order.orderNo) {
        await openOrderDetail(order)
      }
    } catch (e) {
      await refreshAllLists()
      if (!isErrorToastShown(e)) {
        ElMessage.error(getErrorMessage(e) || '发起退款失败')
      }
    } finally {
      refundSubmitting.value = false
    }
  }

  async function openOrderDetail(order: PayOrderRecord) {
    if (!order?.orderNo) return
    detailOrder.value = order
    showDetailDialog.value = true
    detailLoading.value = true
    try {
      const [orderRes, refundsRes] = await Promise.all([
        // 查看详情走只读查询，避免每次打开都触发 POST 同步并写入一条「修改」操作日志
        getPayOrderStatus(order.orderNo),
        getOrderRefunds(order.orderNo),
      ])
      if (orderRes.data) {
        detailOrder.value = orderRes.data
      }
      detailRefunds.value = refundsRes.data || []
      await refreshAllLists()
    } catch (e) {
      if (!isErrorToastShown(e)) {
        ElMessage.error(getErrorMessage(e) || '加载订单详情失败')
      }
    } finally {
      detailLoading.value = false
    }
  }

  async function handleSyncRefund(refund: PayRefundRecord) {
    if (!refund?.refundNo) return
    refundActionLoadingNo.value = refund.refundNo
    try {
      const res = await syncPayRefund(refund.refundNo)
      ElMessage.info(`退款单状态：${refundStatusText(res.data?.status)}`)
      if (detailOrder.value) {
        await openOrderDetail(detailOrder.value)
      } else {
        await refreshAllLists()
      }
    } catch (e) {
      if (!isErrorToastShown(e)) {
        ElMessage.error(getErrorMessage(e) || '同步退款进度失败')
      }
    } finally {
      refundActionLoadingNo.value = ''
    }
  }

  async function handleRetryRefund(refund: PayRefundRecord) {
    if (!refund?.refundNo) return
    refundActionLoadingNo.value = refund.refundNo
    try {
      const res = await retryPayRefund(refund.refundNo)
      if (res.data?.status === 'SUCCESS') {
        ElMessage.success('退款重试成功')
      } else {
        ElMessage.info('退款重试已提交通道处理中')
      }
      if (detailOrder.value) {
        await openOrderDetail(detailOrder.value)
      } else {
        await refreshAllLists()
      }
    } catch (e) {
      if (detailOrder.value) {
        await openOrderDetail(detailOrder.value)
      } else {
        await refreshAllLists()
      }
      if (!isErrorToastShown(e)) {
        ElMessage.error(getErrorMessage(e) || '退款重试失败')
      }
    } finally {
      refundActionLoadingNo.value = ''
    }
  }

  return {
    recentPayOrders,
    recentLoading,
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
  }
}
