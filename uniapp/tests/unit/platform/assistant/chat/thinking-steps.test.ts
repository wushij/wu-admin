import { describe, expect, it } from 'vitest'
import {
  cleanThinkingText,
  formatThinkingDuration,
  normalizeToolLabel,
} from '@/platform/assistant/chat/utils/thinking-steps'

describe('platform/assistant/chat/thinking-steps', () => {
  it('清洗思考标签与冗余空行', () => {
    expect(cleanThinkingText('<think>分析</think>\n\n\n结论')).toBe('分析\n\n结论')
    expect(cleanThinkingText('')).toBe('')
  })

  it('规整工具标签并剔除装饰符号', () => {
    expect(normalizeToolLabel('✓ 查询知识库')).toBe('查询知识库')
    expect(normalizeToolLabel('')).toBe('正在查询系统数据')
  })

  it('思考用时格式化', () => {
    expect(formatThinkingDuration(12000)).toBe('12 秒')
    expect(formatThinkingDuration(65000)).toBe('1 分 05 秒')
    expect(formatThinkingDuration(-1)).toBe('0 秒')
  })
})
