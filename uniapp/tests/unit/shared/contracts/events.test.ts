import { beforeEach, describe, expect, it, vi } from 'vitest'
import { clearAppEvents, emitAppEvent, onAppEvent } from '@/shared/contracts/events'

describe('shared/contracts/events', () => {
  beforeEach(() => {
    clearAppEvents()
  })

  it('订阅后可收到广播', () => {
    const handler = vi.fn()
    onAppEvent('auth:login', handler)
    emitAppEvent('auth:login')
    expect(handler).toHaveBeenCalledTimes(1)
  })

  it('注销后不再收到广播', () => {
    const handler = vi.fn()
    const off = onAppEvent('auth:logout', handler)
    off()
    emitAppEvent('auth:logout')
    expect(handler).not.toHaveBeenCalled()
  })

  it('单个订阅者异常不影响其他订阅者', () => {
    const bad = vi.fn(() => {
      throw new Error('boom')
    })
    const good = vi.fn()
    const spy = vi.spyOn(console, 'error').mockImplementation(() => {})
    onAppEvent('auth:logout', bad)
    onAppEvent('auth:logout', good)
    emitAppEvent('auth:logout')
    expect(good).toHaveBeenCalledTimes(1)
    spy.mockRestore()
  })

  it('不同事件互不干扰', () => {
    const login = vi.fn()
    const logout = vi.fn()
    onAppEvent('auth:login', login)
    onAppEvent('auth:logout', logout)
    emitAppEvent('auth:login')
    expect(login).toHaveBeenCalledTimes(1)
    expect(logout).not.toHaveBeenCalled()
  })
})
