import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useUserStore } from '@/shared/session/user.store'
import { getInfo, login, logout as logoutApi } from '@/shared/session/api'
import { APP_EVENTS, onAppEvent } from '@/shared/contracts/events'
import { resetSecurityConfig, setSecurityConfig } from '@/shared/security/security-config'
import http from '@/shared/http/request'

vi.mock('@/shared/session/api', () => ({
  login: vi.fn(),
  getInfo: vi.fn(),
  logout: vi.fn(),
}))

describe('useUserStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
    resetSecurityConfig()
    setSecurityConfig({
      sm3SignEnabled: false,
      sm2SignEnabled: false,
      sm4EncryptEnabled: false,
      sm2EncryptEnabled: false,
    })
  })

  it('loginAction stores user info from response', async () => {
    vi.mocked(login).mockResolvedValue({
      code: 200,
      data: { userId: 1, username: 'admin', nickname: '管理员' },
    })
    const store = useUserStore()
    await store.loginAction({ username: 'admin', password: 'x' })
    expect(store.isLoggedIn).toBe(true)
    expect(store.userInfo.username).toBe('admin')
    expect(store.userInfo.userId).toBe(1)
  })

  it('getUserInfo loads menus and permissions', async () => {
    vi.mocked(getInfo).mockResolvedValue({
      code: 200,
      data: {
        userId: 2,
        username: 'u1',
        nickname: '用户1',
        roles: ['admin'],
        permissions: ['system:user:list'],
        menus: [{ id: 10, parentId: 0, name: '首页', type: 2, path: '/home' }],
      },
    })
    const store = useUserStore()
    await store.getUserInfo()
    expect(store.menus).toHaveLength(1)
    expect(store.userInfo.permissions).toContain('system:user:list')
  })

  it('logout clears in-memory session', () => {
    const store = useUserStore()
    store.userInfo = { userId: 1, username: 'a' }
    store.menus = [{ id: 1, parentId: 0, name: 'x', type: 2, path: '/' }]
    store.logout()
    expect(store.isLoggedIn).toBe(false)
    expect(store.userInfo).toEqual({})
    expect(store.menus).toEqual([])
  })

  it('logout broadcasts auth:logout event for subscribers', () => {
    const handler = vi.fn()
    const off = onAppEvent(APP_EVENTS.AUTH_LOGOUT, handler)
    const store = useUserStore()
    store.logout()
    expect(handler).toHaveBeenCalledTimes(1)
    off()
  })

  it('logoutAction calls API then clears state', async () => {
    vi.mocked(logoutApi).mockResolvedValue({ code: 200, data: null })
    const store = useUserStore()
    store.userInfo = { userId: 1, username: 'tok' }
    await store.logoutAction()
    expect(logoutApi).toHaveBeenCalled()
    expect(store.isLoggedIn).toBe(false)
  })

  it('getUserInfo retries transient session-sign-init failure once before failing', async () => {
    setSecurityConfig({ sm3SignEnabled: true })
    const postSpy = vi
      .spyOn(http, 'post')
      .mockRejectedValueOnce({ response: { status: 502 }, message: 'Bad Gateway' })
      .mockResolvedValueOnce({ data: { enabled: true, sm3SignKey: 'k1' } } as never)
    vi.mocked(getInfo).mockResolvedValue({
      code: 200,
      data: { userId: 3, username: 'retry', menus: [] },
    })

    const store = useUserStore()
    await store.getUserInfo()
    expect(postSpy).toHaveBeenCalledTimes(2)
    expect(store.userInfo.username).toBe('retry')
    postSpy.mockRestore()
  })

  it('refreshUserStore preserves session on 502 transient error and logs out on 401', async () => {
    const postSpy = vi
      .spyOn(http, 'post')
      .mockResolvedValue({ data: { enabled: false } } as never)
    const store = useUserStore()
    store.userInfo = { userId: 1, username: 'keep' }
    vi.mocked(getInfo).mockRejectedValueOnce({ response: { status: 502 }, message: 'Bad Gateway' })
    await expect(store.refreshUserStore()).rejects.toBeDefined()
    expect(store.isLoggedIn).toBe(true)

    vi.mocked(getInfo).mockRejectedValueOnce({ response: { status: 401 }, message: '登录已过期' })
    await expect(store.refreshUserStore()).rejects.toBeDefined()
    expect(store.isLoggedIn).toBe(false)
    postSpy.mockRestore()
  })
})
