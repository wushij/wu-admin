import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

const mocks = vi.hoisted(() => ({
  emitAppEvent: vi.fn(),
  getToken: vi.fn(() => ''),
  setToken: vi.fn(),
  removeToken: vi.fn(),
  resetSecurityConfig: vi.fn(),
  requestSessionSignKey: vi.fn(async () => null),
  setSecurityConfig: vi.fn(),
  getSecurityConfig: vi.fn(() => ({})),
  isSessionAuthFailureError: vi.fn((err: unknown) => {
    const record = err as { statusCode?: number; message?: string } | null
    if (record?.statusCode === 401 || record?.statusCode === 400 || record?.statusCode === 403) return true
    return Boolean(record?.message?.includes('401') || record?.message?.includes('未授权'))
  }),
}))

vi.mock('@/shared/contracts/events', () => ({ emitAppEvent: mocks.emitAppEvent }))
vi.mock('@/shared/security/token', () => ({
  getToken: mocks.getToken,
  setToken: mocks.setToken,
  removeToken: mocks.removeToken,
}))
vi.mock('@/shared/security/security-config', () => ({
  resetSecurityConfig: mocks.resetSecurityConfig,
  requestSessionSignKey: mocks.requestSessionSignKey,
  setSecurityConfig: mocks.setSecurityConfig,
  getSecurityConfig: mocks.getSecurityConfig,
  isSessionAuthFailureError: mocks.isSessionAuthFailureError,
}))
vi.mock('@/shared/http/client', () => ({ default: {} }))
vi.mock('@/shared/session/api', () => ({
  login: vi.fn(),
  getInfo: vi.fn(),
  logout: vi.fn(),
}))

import { useUserStore } from '@/shared/session/user.store'
import { getInfo } from '@/shared/session/api'

describe('shared/session/user.store', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    mocks.emitAppEvent.mockClear()
    mocks.removeToken.mockClear()
    mocks.resetSecurityConfig.mockClear()
  })

  it('登出时广播 auth:logout、清理密钥与本地 Token', () => {
    const store = useUserStore()
    store.userInfo = { userId: 1, username: 'admin' }
    store.logout()

    expect(mocks.emitAppEvent).toHaveBeenCalledWith('auth:logout')
    expect(mocks.resetSecurityConfig).toHaveBeenCalled()
    expect(mocks.removeToken).toHaveBeenCalled()
    expect(store.userInfo).toEqual({})
    expect(store.token).toBe('')
  })

  it('管理员角色拥有全部权限', () => {
    const store = useUserStore()
    store.userInfo = { roles: ['admin'] }
    expect(store.hasPermission('any:permission:code')).toBe(true)
  })

  it('通配权限拥有全部权限', () => {
    const store = useUserStore()
    store.userInfo = { roles: [], permissions: ['*:*:*'] }
    expect(store.hasPermission('any:permission:code')).toBe(true)
  })

  it('按权限码与菜单树判定权限', () => {
    const store = useUserStore()
    store.userInfo = { roles: ['user'], permissions: ['system:user:list'] }
    store.menus = [
      { id: 1, name: '系统', children: [{ id: 2, name: '用户', permission: 'system:user:query' }] },
    ]
    expect(store.hasPermission('system:user:list')).toBe(true)
    expect(store.hasPermission('system:user:query')).toBe(true)
    expect(store.hasPermission('system:user:delete')).toBe(false)
  })

  it('冷启动网络或 5xx 抖动时不误删本地 Token，明确 401 才清理', async () => {
    mocks.getToken.mockReturnValue('valid-token')
    const store = useUserStore()

    vi.mocked(getInfo).mockRejectedValueOnce({ statusCode: 502, message: '服务暂时不可用' })
    await expect(store.ensureUserLoaded()).rejects.toBeDefined()
    expect(mocks.removeToken).not.toHaveBeenCalled()
    expect(store.token).toBe('valid-token')

    vi.mocked(getInfo).mockRejectedValueOnce({ statusCode: 401, message: '未授权' })
    await expect(store.ensureUserLoaded()).rejects.toBeDefined()
    expect(mocks.removeToken).toHaveBeenCalled()
    expect(store.token).toBe('')
  })
})
