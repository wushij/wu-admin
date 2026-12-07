import { describe, expect, it } from 'vitest'
import { isApiSuccessCode } from '@/shared/http/api-response'

describe('shared/http/api-response', () => {
  it('兼容 code=200 与 code=0 两种成功码', () => {
    expect(isApiSuccessCode(200)).toBe(true)
    expect(isApiSuccessCode(0)).toBe(true)
  })

  it('非成功码返回 false', () => {
    expect(isApiSuccessCode(401)).toBe(false)
    expect(isApiSuccessCode(500)).toBe(false)
    expect(isApiSuccessCode(undefined)).toBe(false)
    expect(isApiSuccessCode('200')).toBe(false)
  })
})
