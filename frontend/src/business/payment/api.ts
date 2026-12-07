import { get, post } from '@/shared/http/request'
import type { PayOrderRecord, PayRefundRecord } from './types'

/**
 * 支付交易与退款接口（后端 @RequestMapping("/pay")）。
 *
 * <p>从 api/system/config 拆出后归入 business/payment，与后端 payment 上下文同构。</p>
 */

export function getPayOrderStatus(orderNo: string) {
  return get<PayOrderRecord>(`/pay/order/${orderNo}`)
}

export function getRecentPayOrders(limit = 5) {
  return get<PayOrderRecord[]>('/pay/order/recent', { limit })
}

export function getPayOrderPage(params: {
  page: number
  size: number
  orderNo?: string
  payType?: string
  status?: string
}) {
  const query: Record<string, unknown> = {
    page: params.page,
    size: params.size,
  }
  if (params.orderNo) query.orderNo = params.orderNo
  if (params.payType) query.payType = params.payType
  if (params.status) query.status = params.status
  return get<{ list: PayOrderRecord[]; total: number }>('/pay/order/page', query)
}

export function syncPayOrder(orderNo: string) {
  return post<PayOrderRecord>(`/pay/order/${encodeURIComponent(orderNo)}/sync`)
}

export function refundPayOrder(orderNo: string, data: { refundAmount?: string; reason?: string }) {
  return post<PayRefundRecord>(`/pay/order/${encodeURIComponent(orderNo)}/refund`, data)
}

export function getOrderRefunds(orderNo: string) {
  return get<PayRefundRecord[]>(`/pay/order/${encodeURIComponent(orderNo)}/refunds`)
}

export function syncPayRefund(refundNo: string) {
  return post<PayRefundRecord>(`/pay/refund/${encodeURIComponent(refundNo)}/sync`)
}

export function retryPayRefund(refundNo: string) {
  return post<PayRefundRecord>(`/pay/refund/${encodeURIComponent(refundNo)}/retry`, {})
}
