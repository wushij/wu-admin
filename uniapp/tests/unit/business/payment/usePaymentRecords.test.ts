import { beforeEach, describe, expect, it, vi } from 'vitest'

const apiMocks = vi.hoisted(() => ({
  getRecentPayOrders: vi.fn(),
  getPayOrderPage: vi.fn(),
  getPayOrderStatus: vi.fn(),
  syncPayOrder: vi.fn(),
  refundPayOrder: vi.fn(),
  getOrderRefunds: vi.fn(),
  syncPayRefund: vi.fn(),
  retryPayRefund: vi.fn(),
}))

vi.mock('@/business/payment/api', () => apiMocks)

import { usePaymentRecords } from '@/business/payment/composables/usePaymentRecords'
import type { PayOrderRecord, PayRefundRecord } from '@/business/payment/types'

describe('business/payment/composables/usePaymentRecords', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    ;(uni.showToast as ReturnType<typeof vi.fn>).mockClear()
  })

  it('打开订单详情会拉取最新订单状态与退款单列表，且支持同步与重试', async () => {
    const order: PayOrderRecord = {
      orderNo: 'PAY20261207001',
      payType: 'wechat',
      status: 'PAID',
      amount: '1.00',
      amountCents: 100,
      refundableAmount: '1.00',
      refundableCents: 100,
      refundable: true,
    }
    const refunds: PayRefundRecord[] = [
      {
        refundNo: 'REF20261207001',
        orderNo: 'PAY20261207001',
        refundCents: 50,
        refundAmount: '0.50',
        status: 'PROCESSING',
      },
    ]

    apiMocks.getPayOrderStatus.mockResolvedValue({ data: { ...order, status: 'REFUNDING' } })
    apiMocks.getOrderRefunds.mockResolvedValue({ data: refunds })
    apiMocks.syncPayRefund.mockResolvedValue({ data: { ...refunds[0], status: 'SUCCESS' } })
    apiMocks.retryPayRefund.mockResolvedValue({ data: { ...refunds[0], status: 'SUCCESS' } })

    const records = usePaymentRecords()
    await records.openOrderDetail(order)

    expect(records.showDetailSheet.value).toBe(true)
    expect(records.detailOrder.value?.status).toBe('REFUNDING')
    expect(records.detailRefunds.value).toHaveLength(1)

    await records.handleSyncRefund(refunds[0])
    expect(apiMocks.syncPayRefund).toHaveBeenCalledWith('REF20261207001')
    expect(uni.showToast).toHaveBeenCalled()

    await records.handleRetryRefund({ ...refunds[0], status: 'FAILED' })
    expect(apiMocks.retryPayRefund).toHaveBeenCalledWith('REF20261207001')
  })

  it('打开退款面板支持自定义金额与全额填充校验，提交成功关闭面板', async () => {
    const order: PayOrderRecord = {
      orderNo: 'PAY20261207002',
      payType: 'alipay',
      status: 'PAID',
      amount: '2.00',
      amountCents: 200,
      refundedCents: 50,
      refundableCents: 150,
      refundableAmount: '1.50',
      refundable: true,
    }
    apiMocks.refundPayOrder.mockResolvedValue({
      data: {
        refundNo: 'REF20261207002',
        orderNo: 'PAY20261207002',
        refundCents: 50,
        refundAmount: '0.50',
        status: 'SUCCESS',
      },
    })

    const records = usePaymentRecords()
    records.openRefundModal(order)
    expect(records.showRefundSheet.value).toBe(true)
    expect(records.refundForm.refundAmount).toBe('1.50')

    // 超额校验拦截提交
    records.refundForm.refundAmount = '2.00'
    await records.submitRefund()
    expect(apiMocks.refundPayOrder).not.toHaveBeenCalled()
    expect(records.refundAmountError.value).toContain('¥1.50')

    // 一键全额与部分退款
    records.fillFullRefundAmount()
    expect(records.refundForm.refundAmount).toBe('1.50')

    records.refundForm.refundAmount = '0.50'
    records.refundForm.reason = '部分退款'
    await records.submitRefund()
    expect(apiMocks.refundPayOrder).toHaveBeenCalledWith('PAY20261207002', {
      refundAmount: '0.50',
      reason: '部分退款',
    })
    expect(records.showRefundSheet.value).toBe(false)
  })
})
