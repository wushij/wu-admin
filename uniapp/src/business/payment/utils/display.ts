export type StatusEffect = 'success' | 'warning' | 'danger' | 'primary' | 'default'

export function payChannelText(payType?: string): string {
  if (payType === 'wechat') return '微信支付'
  if (payType === 'alipay') return '支付宝'
  return payType || '-'
}

export function orderStatusText(status?: string): string {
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

export function orderStatusEffect(status?: string): StatusEffect {
  switch (status) {
    case 'PAID': return 'success'
    case 'PENDING':
    case 'PARTIAL_REFUNDED': return 'warning'
    case 'REFUNDING': return 'primary'
    case 'REFUNDED':
    case 'CLOSED': return 'default'
    default: return 'default'
  }
}

export function refundStatusText(status?: string): string {
  switch (status) {
    case 'PROCESSING': return '退款中'
    case 'SUCCESS': return '退款成功'
    case 'FAILED': return '退款失败'
    case 'CLOSED': return '已关闭'
    case 'ABNORMAL': return '退款异常'
    default: return status || '-'
  }
}

export function refundStatusEffect(status?: string): StatusEffect {
  switch (status) {
    case 'SUCCESS': return 'success'
    case 'PROCESSING': return 'primary'
    case 'FAILED':
    case 'ABNORMAL': return 'danger'
    case 'CLOSED': return 'default'
    default: return 'default'
  }
}

export function parseYuanToCents(amountStr: string): number {
  const [intPart, fracPart = ''] = amountStr.split('.')
  return Number(intPart) * 100 + Number(fracPart.padEnd(2, '0'))
}

export function formatMoney(amount?: string, cents?: number): string {
  if (amount && amount.trim()) return amount
  if (typeof cents === 'number' && Number.isFinite(cents)) {
    return (cents / 100).toFixed(2)
  }
  return '0.00'
}

export interface RefundFormValidation {
  amountError: string
  reasonError: string
  valid: boolean
  amountStr: string
  reason: string
}

/** 校验移动端原路退款表单（与后端 PayRefundPolicy 及 PC 端对齐） */
export function validateRefundForm(
  rawAmount: string,
  maxCents: number,
  rawReason: string,
): RefundFormValidation {
  const amountStr = rawAmount.trim()
  const reason = rawReason.trim()
  let amountError = ''
  let reasonError = ''

  if (!/^\d+(\.\d{1,2})?$/.test(amountStr) || Number(amountStr) <= 0) {
    amountError = '请输入大于 0 的合法金额（最多两位小数）'
  } else {
    const reqCents = parseYuanToCents(amountStr)
    if (reqCents <= 0) {
      amountError = '退款金额必须大于 0'
    } else if (maxCents > 0 && reqCents > maxCents) {
      amountError = `退款金额不能超过当前可退金额 ¥${(maxCents / 100).toFixed(2)}`
    }
  }

  if (reason && reason.length < 2) {
    reasonError = '退款原因至少需要 2 个字符'
  } else if (reason.length > 80) {
    reasonError = '退款原因最多 80 个字符'
  }

  return {
    amountError,
    reasonError,
    valid: !amountError && !reasonError,
    amountStr,
    reason,
  }
}
