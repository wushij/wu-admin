/**
 * business/payment 公开 Facade（最小导出契约）。
 *
 * 唯一外部消费方：platform/config/settings（登记白名单）。
 * 内部页面与单测直接引用子目录实现，严禁为内部页面扩张 Facade 导出面。
 */
export { default as PaymentRecordsCard } from './components/PaymentRecordsCard.vue'
export { default as PaymentDetailSheet } from './components/PaymentDetailSheet.vue'
export { default as PaymentRefundSheet } from './components/PaymentRefundSheet.vue'
export { usePaymentRecords } from './composables/usePaymentRecords'
export { orderStatusText, orderStatusEffect } from './utils/display'
export { getPayOrderStatus } from './api'
export type { PayOrderRecord } from './types'
