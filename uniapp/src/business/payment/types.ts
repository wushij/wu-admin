/** 支付业务域类型（对齐后端 PayOrderVO / PayRefundVO 与 PC 端类型） */

export interface PayOrderRecord {
  id?: number
  orderNo: string
  payType?: string
  subject?: string
  status?: string
  transactionId?: string
  amount?: string
  amountCents?: number
  refundedCents?: number
  refundableCents?: number
  refundedAmount?: string
  refundableAmount?: string
  latestRefundNo?: string
  latestRefundStatus?: string
  refundable?: boolean
  createTime?: string
  paidTime?: string
  refundTime?: string
}

export interface PayRefundRecord {
  id?: number
  refundNo: string
  orderNo: string
  payType?: string
  refundCents: number
  totalCents?: number
  refundAmount: string
  totalAmount?: string
  reason?: string
  status: string
  channelRefundId?: string
  failMsg?: string
  operatorId?: number
  operatorName?: string
  refundedTime?: string
  createTime?: string
}

export interface PayOrderPageQuery {
  page: number
  size: number
  orderNo?: string
  payType?: string
  status?: string
}

export interface PayOrderPageResult {
  list: PayOrderRecord[]
  total: number
}
