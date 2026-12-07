import { describe, expect, it } from 'vitest'
import {
  emitToast,
  hasToastOverride,
  registerToastOverride,
} from '@/shared/contracts/toast'

describe('shared/contracts/toast', () => {
  it('未注册覆盖实现时返回 false，交由调用方回退原生 Toast', () => {
    expect(hasToastOverride()).toBe(false)
    expect(emitToast('提示')).toBe(false)
  })

  it('注册覆盖实现后由覆盖实现接管', () => {
    const calls: Array<{ message: string; type: string }> = []
    const unregister = registerToastOverride((message, type) => {
      calls.push({ message, type })
      return true
    })

    expect(hasToastOverride()).toBe(true)
    expect(emitToast('保存成功', 'success')).toBe(true)
    expect(calls).toEqual([{ message: '保存成功', type: 'success' }])

    unregister()
    expect(hasToastOverride()).toBe(false)
  })

  it('覆盖实现返回 false 时继续回退', () => {
    const unregister = registerToastOverride(() => false)
    expect(emitToast('提示', 'warning')).toBe(false)
    unregister()
  })

  it('注销旧覆盖实现不会误删后注册的实现', () => {
    const unregisterFirst = registerToastOverride(() => true)
    const unregisterSecond = registerToastOverride(() => true)
    unregisterFirst()
    expect(hasToastOverride()).toBe(true)
    unregisterSecond()
    expect(hasToastOverride()).toBe(false)
  })
})
