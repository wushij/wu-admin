import { describe, expect, it } from 'vitest'
import {
  formatBytes,
  formatDateTime,
  formatPercent,
  summarizeText,
} from '@/shared/utils/format'

describe('shared/utils/format', () => {
  it('格式化字节', () => {
    expect(formatBytes(0)).toBe('0 B')
    expect(formatBytes(1024)).toBe('1.0 KB')
    expect(formatBytes(1024 * 1024 * 2)).toBe('2.0 MB')
    expect(formatBytes(undefined)).toBe('—')
  })

  it('格式化百分比', () => {
    expect(formatPercent(50)).toBe('50.0%')
    expect(formatPercent(null)).toBe('—')
  })

  it('截断长文本', () => {
    expect(summarizeText('1234567890', 5)).toBe('12345…')
    expect(summarizeText('abc', 5)).toBe('abc')
  })

  it('格式化日期时间', () => {
    expect(formatDateTime('2026-12-07 08:09:10')).toBe('2026-12-07 08:09')
    expect(formatDateTime('2026-12-07 08:09:10', true)).toBe('2026-12-07 08:09:10')
  })
})
