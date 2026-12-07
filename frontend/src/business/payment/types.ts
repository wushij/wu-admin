export interface PayOrderRecord {
  id?: number
  orderNo: string
  payType: string
  subject?: string
  status: string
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
  payType: string
  refundCents: number
  totalCents: number
  refundAmount: string
  totalAmount: string
  reason?: string
  status: string
  channelRefundId?: string
  failMsg?: string
  operatorId?: number
  operatorName?: string
  refundedTime?: string
  createTime?: string
}
