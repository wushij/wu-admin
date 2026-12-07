import { computed, reactive, ref, shallowRef, watch } from 'vue'
import {
  getOrderRefunds,
  getPayOrderPage,
  getPayOrderStatus,
  getRecentPayOrders,
  refundPayOrder,
  retryPayRefund,
  syncPayOrder,
  syncPayRefund,
} from '../api'
import type { PayOrderRecord, PayRefundRecord } from '../types'
import {
  formatMoney,
  orderStatusText,
  refundStatusText,
  validateRefundForm,
} from '../utils/display'

const PAGE_SIZE = 15

/**
 * 支付记录与退款编排（对齐 PC 端 usePaymentRecords）：
 * - 最近订单卡片列表
 * - 全部订单分页与多维筛选
 * - 主动查单 / 同步进度
 * - 自定义部分/全额原路退款
 * - 订单与退款明细（含单笔退款同步与失败重试）
 */
export function usePaymentRecords() {
  // —— 最近订单（配置中心卡片） ——
  const recentPayOrders = ref<PayOrderRecord[]>([])
  const recentLoading = ref(false)
  const hasLoadedRecent = ref(false)
  const paySyncingOrderNo = ref('')

  // —— 全部订单分页列表（支付与退款记录页） ——
  const orderPageList = shallowRef<PayOrderRecord[]>([])
  const orderPageLoading = ref(false)
  const orderPageRefreshing = ref(false)
  const orderPageNo = ref(1)
  const orderPageTotal = ref(0)
  const hasLoadedPage = ref(false)
  const orderSearch = reactive({
    orderNo: '',
    payType: '',
    status: '',
  })

  const orderPageFinished = computed(
    () => orderPageList.value.length >= orderPageTotal.value && orderPageTotal.value > 0,
  )
  const orderPageEmpty = computed(
    () => !orderPageLoading.value && !orderPageRefreshing.value && orderPageList.value.length === 0,
  )

  // —— 发起原路退款表单（BottomSheet） ——
  const showRefundSheet = ref(false)
  const refundTargetOrder = ref<PayOrderRecord | null>(null)
  const refundSubmitting = ref(false)
  const refundForm = reactive({
    refundAmount: '0.01',
    reason: '',
  })
  const refundAmountError = ref('')
  const refundReasonError = ref('')

  // —— 订单与退款明细（BottomSheet） ——
  const showDetailSheet = ref(false)
  const detailOrder = ref<PayOrderRecord | null>(null)
  const detailRefunds = ref<PayRefundRecord[]>([])
  const detailLoading = ref(false)
  const refundActionLoadingNo = ref('')

  async function loadRecentPayOrders() {
    hasLoadedRecent.value = true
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

  async function loadOrderPage(reset = false) {
    if (orderPageLoading.value && !reset) return
    if (!reset && orderPageFinished.value) return
    hasLoadedPage.value = true
    orderPageLoading.value = true
    try {
      const current = reset ? 1 : orderPageNo.value
      const res = await getPayOrderPage({
        page: current,
        size: PAGE_SIZE,
        orderNo: orderSearch.orderNo.trim() || undefined,
        payType: orderSearch.payType || undefined,
        status: orderSearch.status || undefined,
      })
      const rows = res.data?.list || []
      orderPageTotal.value = res.data?.total || 0
      if (reset) {
        orderPageList.value = rows
        orderPageNo.value = 2
      } else {
        orderPageList.value = [...orderPageList.value, ...rows]
        orderPageNo.value += 1
      }
    } catch {
      // HTTP 层已统一展示错误提示
    } finally {
      orderPageLoading.value = false
      orderPageRefreshing.value = false
    }
  }

  async function refreshOrderPage(options?: { silent?: boolean }) {
    if (!options?.silent) orderPageRefreshing.value = true
    orderPageNo.value = 1
    orderPageTotal.value = 0
    await loadOrderPage(true)
  }

  function loadMoreOrderPage() {
    if (orderPageLoading.value || orderPageRefreshing.value) return
    void loadOrderPage(false)
  }

  async function resetOrderSearch() {
    orderSearch.orderNo = ''
    orderSearch.payType = ''
    orderSearch.status = ''
    await refreshOrderPage()
  }

  async function refreshAllLists() {
    const tasks: Promise<unknown>[] = []
    if (hasLoadedRecent.value) {
      tasks.push(loadRecentPayOrders())
    }
    if (hasLoadedPage.value) {
      tasks.push(refreshOrderPage({ silent: true }))
    }
    await Promise.all(tasks)
  }

  async function syncPayOrderAction(order: PayOrderRecord) {
    if (!order?.orderNo) return
    paySyncingOrderNo.value = order.orderNo
    try {
      const res = await syncPayOrder(order.orderNo)
      const latest = res.data
      if (latest && detailOrder.value?.orderNo === latest.orderNo) {
        detailOrder.value = latest
      }
      await refreshAllLists()
      if (latest?.status === 'PAID') {
        uni.showToast({ title: '订单状态已同步为已支付', icon: 'success' })
      } else if (latest?.status === 'REFUNDED' || latest?.status === 'PARTIAL_REFUNDED') {
        uni.showToast({ title: '退款状态已同步更新', icon: 'success' })
      } else {
        uni.showToast({ title: `当前状态：${orderStatusText(latest?.status)}`, icon: 'none' })
      }
    } catch {
      // HTTP 层已统一展示错误提示
    } finally {
      paySyncingOrderNo.value = ''
    }
  }

  function openRefundModal(order: PayOrderRecord) {
    if (!order) return
    refundTargetOrder.value = order
    refundForm.refundAmount = formatMoney(
      order.refundableAmount,
      order.refundableCents ?? order.amountCents ?? 1,
    )
    refundForm.reason = '测试订单原路退款'
    refundAmountError.value = ''
    refundReasonError.value = ''
    showRefundSheet.value = true
  }

  function fillFullRefundAmount() {
    const order = refundTargetOrder.value
    if (!order) return
    refundForm.refundAmount = formatMoney(
      order.refundableAmount,
      order.refundableCents ?? order.amountCents,
    )
    refundAmountError.value = ''
  }

  function clearRefundErrors() {
    refundAmountError.value = ''
    refundReasonError.value = ''
  }

  watch(
    () => refundForm.refundAmount,
    () => {
      refundAmountError.value = ''
    },
    { flush: 'sync' },
  )

  watch(
    () => refundForm.reason,
    () => {
      refundReasonError.value = ''
    },
    { flush: 'sync' },
  )

  async function submitRefund() {
    const order = refundTargetOrder.value
    if (!order || refundSubmitting.value) return

    const maxCents = order.refundableCents ?? order.amountCents ?? 0
    const check = validateRefundForm(refundForm.refundAmount, maxCents, refundForm.reason)
    refundAmountError.value = check.amountError
    refundReasonError.value = check.reasonError
    if (!check.valid) return

    refundSubmitting.value = true
    try {
      const res = await refundPayOrder(order.orderNo, {
        refundAmount: check.amountStr,
        reason: check.reason || undefined,
      })
      showRefundSheet.value = false
      const refund = res.data
      if (refund?.status === 'SUCCESS') {
        uni.showToast({ title: '原路退款成功', icon: 'success' })
      } else {
        uni.showToast({ title: '退款已提交处理中，请稍后同步', icon: 'none' })
      }
      await refreshAllLists()
      if (showDetailSheet.value && detailOrder.value?.orderNo === order.orderNo) {
        await openOrderDetail(order)
      }
    } catch {
      await refreshAllLists()
    } finally {
      refundSubmitting.value = false
    }
  }

  async function openOrderDetail(order: PayOrderRecord) {
    if (!order?.orderNo) return
    const isSameOrder = showDetailSheet.value && detailOrder.value?.orderNo === order.orderNo
    detailOrder.value = order
    if (!isSameOrder) {
      detailRefunds.value = []
    }
    showDetailSheet.value = true
    detailLoading.value = true
    try {
      const [orderRes, refundsRes] = await Promise.all([
        getPayOrderStatus(order.orderNo),
        getOrderRefunds(order.orderNo),
      ])
      if (orderRes.data) {
        detailOrder.value = orderRes.data
      }
      detailRefunds.value = refundsRes.data || []
      await refreshAllLists()
    } catch {
      // HTTP 层已统一展示错误提示
    } finally {
      detailLoading.value = false
    }
  }

  async function handleSyncRefund(refund: PayRefundRecord) {
    if (!refund?.refundNo || refundActionLoadingNo.value) return
    refundActionLoadingNo.value = refund.refundNo
    try {
      const res = await syncPayRefund(refund.refundNo)
      uni.showToast({ title: `退款状态：${refundStatusText(res.data?.status)}`, icon: 'none' })
      if (detailOrder.value) {
        await openOrderDetail(detailOrder.value)
      } else {
        await refreshAllLists()
      }
    } catch {
      // HTTP 层已统一展示错误提示
    } finally {
      refundActionLoadingNo.value = ''
    }
  }

  async function handleRetryRefund(refund: PayRefundRecord) {
    if (!refund?.refundNo || refundActionLoadingNo.value) return
    refundActionLoadingNo.value = refund.refundNo
    try {
      const res = await retryPayRefund(refund.refundNo)
      if (res.data?.status === 'SUCCESS') {
        uni.showToast({ title: '退款重试成功', icon: 'success' })
      } else {
        uni.showToast({ title: '退款重试已提交处理中', icon: 'none' })
      }
      if (detailOrder.value) {
        await openOrderDetail(detailOrder.value)
      } else {
        await refreshAllLists()
      }
    } catch {
      if (detailOrder.value) {
        await openOrderDetail(detailOrder.value)
      } else {
        await refreshAllLists()
      }
    } finally {
      refundActionLoadingNo.value = ''
    }
  }

  return {
    recentPayOrders,
    recentLoading,
    paySyncingOrderNo,
    orderPageList,
    orderPageLoading,
    orderPageRefreshing,
    orderPageFinished,
    orderPageEmpty,
    orderPageTotal,
    orderSearch,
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
    refreshOrderPage,
    loadMoreOrderPage,
    resetOrderSearch,
    syncPayOrderAction,
    openRefundModal,
    fillFullRefundAmount,
    clearRefundErrors,
    submitRefund,
    openOrderDetail,
    handleSyncRefund,
    handleRetryRefund,
  }
}
