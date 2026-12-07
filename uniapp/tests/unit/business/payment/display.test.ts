import { describe, expect, it } from 'vitest'
import {
  formatMoney,
  orderStatusEffect,
  orderStatusText,
  parseYuanToCents,
  payChannelText,
  refundStatusEffect,
  refundStatusText,
  validateRefundForm,
} from '@/business/payment/utils/display'

describe('business/payment/utils/display', () => {
  it('渠道与状态文本映射准确', () => {
    expect(payChannelText('wechat')).toBe('微信支付')
    expect(payChannelText('alipay')).toBe('支付宝')
    expect(payChannelText('')).toBe('-')

    expect(orderStatusText('PENDING')).toBe('待支付')
    expect(orderStatusText('PAID')).toBe('已支付')
    expect(orderStatusText('REFUNDING')).toBe('退款中')
    expect(orderStatusText('PARTIAL_REFUNDED')).toBe('部分退款')
    expect(orderStatusText('REFUNDED')).toBe('已退款')
    expect(orderStatusText('CLOSED')).toBe('已关闭')

    expect(orderStatusEffect('PAID')).toBe('success')
    expect(orderStatusEffect('PARTIAL_REFUNDED')).toBe('warning')
    expect(orderStatusEffect('REFUNDING')).toBe('primary')

    expect(refundStatusText('PROCESSING')).toBe('退款中')
    expect(refundStatusText('SUCCESS')).toBe('退款成功')
    expect(refundStatusText('FAILED')).toBe('退款失败')
    expect(refundStatusText('ABNORMAL')).toBe('退款异常')
    expect(refundStatusEffect('SUCCESS')).toBe('success')
    expect(refundStatusEffect('FAILED')).toBe('danger')
  })

  it('金额格式化与元转分精度准确', () => {
    expect(formatMoney('12.30', 999)).toBe('12.30')
    expect(formatMoney(undefined, 105)).toBe('1.05')
    expect(formatMoney('', 0)).toBe('0.00')
    expect(formatMoney()).toBe('0.00')

    expect(parseYuanToCents('0.01')).toBe(1)
    expect(parseYuanToCents('12.3')).toBe(1230)
    expect(parseYuanToCents('100')).toBe(10000)
  })

  it('退款表单校验覆盖非法金额、超额与原因长度', () => {
    const invalidFormat = validateRefundForm('abc', 100, '正常原因')
    expect(invalidFormat.valid).toBe(false)
    expect(invalidFormat.amountError).toContain('合法金额')

    const zeroAmount = validateRefundForm('0.00', 100, '正常原因')
    expect(zeroAmount.valid).toBe(false)
    expect(zeroAmount.amountError).toContain('大于 0')

    const overMax = validateRefundForm('1.50', 100, '正常原因')
    expect(overMax.valid).toBe(false)
    expect(overMax.amountError).toContain('¥1.00')

    const shortReason = validateRefundForm('0.50', 100, '退')
    expect(shortReason.valid).toBe(false)
    expect(shortReason.reasonError).toContain('至少需要 2 个字符')

    const validPartial = validateRefundForm('0.50', 100, '部分退款测试')
    expect(validPartial.valid).toBe(true)
    expect(validPartial.amountError).toBe('')
    expect(validPartial.reasonError).toBe('')
    expect(validPartial.amountStr).toBe('0.50')

    const validEmptyReason = validateRefundForm('1.00', 100, '   ')
    expect(validEmptyReason.valid).toBe(true)
    expect(validEmptyReason.reason).toBe('')
  })
})
