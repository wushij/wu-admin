import { describe, expect, it } from 'vitest'
import {
  extractApiErrorMessage,
  isBenignRequestError,
  isBenignUniRuntimeError,
} from '@/shared/http/error'

describe('shared/http/error', () => {
  it('优先读取响应体 message', () => {
    expect(
      extractApiErrorMessage({ response: { data: { message: '用户名已存在' } } }),
    ).toBe('用户名已存在')
  })

  it('网络超时映射为中文提示', () => {
    expect(extractApiErrorMessage({ errMsg: 'request:fail timeout' })).toBe(
      '请求超时，请稍后重试',
    )
  })

  it('取消请求映射为中文提示', () => {
    expect(extractApiErrorMessage({ code: 'ERR_CANCELED' })).toBe('请求已取消')
  })

  it('HTTP 502 映射为服务不可用', () => {
    expect(
      extractApiErrorMessage({ code: 'ERR_BAD_STATUS', response: { statusCode: 502 } }),
    ).toBe('服务暂时不可用，请稍后重试')
  })

  it('空值返回兜底文案', () => {
    expect(extractApiErrorMessage(null, '操作失败')).toBe('操作失败')
  })

  it('识别切后台导致的请求取消为良性错误', () => {
    expect(isBenignRequestError({ code: 'ERR_CANCELED' })).toBe(true)
    expect(isBenignRequestError({ errMsg: 'request:fail abort' })).toBe(true)
    expect(isBenignRequestError({ errMsg: 'request:fail timeout' })).toBe(false)
  })

  it('识别平台良性运行时异常', () => {
    expect(isBenignUniRuntimeError({ errMsg: 'closeSocket:fail not connected' })).toBe(true)
    expect(isBenignUniRuntimeError(new Error('Maximum call stack size exceeded'))).toBe(true)
    expect(isBenignUniRuntimeError(new Error('真实业务异常'))).toBe(false)
  })
})
