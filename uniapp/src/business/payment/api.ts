import { get, post } from '@/shared/http/client'
import type { PayOrderPageQuery, PayOrderPageResult, PayOrderRecord, PayRefundRecord } from './types'

/** 查询单笔支付订单状态 */
export function getPayOrderStatus(orderNo: string) {
  return get<PayOrderRecord>(`/pay/order/${encodeURIComponent(orderNo)}`)
}

/** 最近支付记录（移动端配置中心支付测试用） */
export function getRecentPayOrders(limit = 5) {
  return get<PayOrderRecord[]>('/pay/order/recent', { limit })
}

/** 分页查询支付订单记录 */
export function getPayOrderPage(params: PayOrderPageQuery) {
  const query: Record<string, unknown> = {
    page: params.page,
    size: params.size,
  }
  if (params.orderNo) query.orderNo = params.orderNo
  if (params.payType) query.payType = params.payType
  if (params.status) query.status = params.status
  return get<PayOrderPageResult>('/pay/order/page', query)
}

/** 主动向支付渠道查单并同步本地状态 */
export function syncPayOrder(orderNo: string) {
  return post<PayOrderRecord>(`/pay/order/${encodeURIComponent(orderNo)}/sync`)
}

/** 发起原路退款 */
export function refundPayOrder(orderNo: string, data: { refundAmount?: string; reason?: string }) {
  return post<PayRefundRecord>(`/pay/order/${encodeURIComponent(orderNo)}/refund`, data)
}

/** 查询订单退款记录 */
export function getOrderRefunds(orderNo: string) {
  return get<PayRefundRecord[]>(`/pay/order/${encodeURIComponent(orderNo)}/refunds`)
}

/** 主动同步单笔退款进度 */
export function syncPayRefund(refundNo: string) {
  return post<PayRefundRecord>(`/pay/refund/${encodeURIComponent(refundNo)}/sync`)
}

/** 退款失败重试 */
export function retryPayRefund(refundNo: string) {
  return post<PayRefundRecord>(`/pay/refund/${encodeURIComponent(refundNo)}/retry`, {})
}
