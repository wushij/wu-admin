import { get, put, post, del } from '@/utils/request'
import type { AxiosRequestConfig } from 'axios'
import type {
  PayOrderRecord,
  PayRefundRecord,
  SmsLogRecord,
  EmailLogRecord,
  CustomWebSearchEngine,
  TavilyUsageVO,
  WebSearchTestResultVO,
} from '@/types/config'

export interface ConfigGroup {
  groupCode: string
  groupName?: string
  configValue?: string
  remark?: string
  createTime?: string
  updateTime?: string
}

export interface TestPaymentResult {
  orderNo: string
  qrcode?: string
  payUrl?: string
}

export function listConfigGroups() {
  return get<ConfigGroup[]>('/system/config-group/list')
}

export function getConfigGroup(groupCode: string, config: AxiosRequestConfig = {}) {
  return get<ConfigGroup>(`/system/config-group/${groupCode}`, undefined, config)
}

export function updateConfigGroup(groupCode: string, configValue: string) {
  return put(`/system/config-group/${groupCode}`, { configValue })
}

export function getStorageConfig(params?: Record<string, unknown>) {
  return get<import('@/types/config').StorageConfigVO>('/system/config-group/storage', params)
}

export function updateStorageConfig(data: import('@/types/config').StorageConfigDTO) {
  return put<boolean>('/system/config-group/storage', data)
}

export function testStorageConfig(data: import('@/types/config').StorageConfigDTO) {
  return post<boolean>('/system/config-group/test-storage', data)
}

export function testPayment(type: 'wechat' | 'alipay') {
  return post<TestPaymentResult>('/system/config-group/test-payment', { type })
}

export function getPayOrderStatus(orderNo: string) {
  return get<PayOrderRecord>(`/pay/order/${orderNo}`)
}

export function getRecentPayOrders(limit = 6) {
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

export function testSms(phone: string, templateCode?: string) {
  return post<boolean>('/system/config-group/test-sms', {
    phone,
    ...(templateCode ? { templateCode } : {}),
  })
}

export function testEmail(toEmail: string) {
  return post<boolean>('/system/config-group/test-email', { toEmail })
}

export function getRecentSmsLogs(limit = 5) {
  return get<SmsLogRecord[]>('/system/config-group/sms-logs/recent', { limit })
}

export function getSmsLogs(params: {
  page: number
  size: number
  phone?: string
  status?: number | null
}) {
  const query: Record<string, unknown> = {
    page: params.page,
    size: params.size,
  }
  if (params.phone) query.phone = params.phone
  if (params.status != null) query.status = params.status
  return get<{ list: SmsLogRecord[]; total: number }>('/system/config-group/sms-logs', query)
}

export function getRecentEmailLogs(limit = 5) {
  return get<EmailLogRecord[]>('/system/config-group/email-logs/recent', { limit })
}

export function getEmailLogs(params: {
  page: number
  size: number
  email?: string
  status?: number | null
}) {
  const query: Record<string, unknown> = {
    page: params.page,
    size: params.size,
  }
  if (params.email) query.email = params.email
  if (params.status != null) query.status = params.status
  return get<{ list: EmailLogRecord[]; total: number }>('/system/config-group/email-logs', query)
}

export function deleteSmsLog(id: number | string) {
  return del<boolean>(`/system/config-group/sms-logs/${id}`)
}

export function deleteBatchSmsLogs(ids: (number | string)[]) {
  return del<boolean>('/system/config-group/sms-logs/batch', { data: ids })
}

export function cleanSmsLogs() {
  return del<boolean>('/system/config-group/sms-logs/clean')
}

export function deleteEmailLog(id: number | string) {
  return del<boolean>(`/system/config-group/email-logs/${id}`)
}

export function deleteBatchEmailLogs(ids: (number | string)[]) {
  return del<boolean>('/system/config-group/email-logs/batch', { data: ids })
}

export function cleanEmailLogs() {
  return del<boolean>('/system/config-group/email-logs/clean')
}

export function queryTavilyUsage(apiKey?: string) {
  return post<TavilyUsageVO>('/system/config-group/web-search/tavily-usage', { apiKey: apiKey || '' })
}

export function testCustomWebSearchEngine(engine: CustomWebSearchEngine, query?: string) {
  return post<WebSearchTestResultVO>('/system/config-group/web-search/test-custom', { engine, query })
}

