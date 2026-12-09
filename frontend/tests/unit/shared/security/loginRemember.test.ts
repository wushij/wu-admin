import { beforeEach, describe, expect, it } from 'vitest'
import {
  LOGIN_REMEMBER_STORAGE_KEY,
  clearLoginRemember,
  loadLoginRemember,
  saveLoginRemember,
} from '@/shared/security/loginRemember'

describe('loginRemember', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  it('saves and loads the account name', () => {
    saveLoginRemember({
      mode: 'account',
      rememberMe: true,
      username: 'admin',
    })
    expect(loadLoginRemember()).toEqual({
      mode: 'account',
      rememberMe: true,
      username: 'admin',
    })
  })

  it('never writes a password to localStorage', () => {
    saveLoginRemember({ mode: 'account', rememberMe: true, username: 'admin' })
    const raw = localStorage.getItem(LOGIN_REMEMBER_STORAGE_KEY) ?? ''
    expect(raw).not.toContain('password')
    expect(raw).not.toContain('passwordEnc')
  })

  it('wipes a password left behind by an older version', () => {
    // 历史版本把口令做过一次 Base64 编码后写进本地存储，读取时必须顺手抹掉
    localStorage.setItem(
      LOGIN_REMEMBER_STORAGE_KEY,
      JSON.stringify({
        mode: 'account',
        rememberMe: true,
        username: 'admin',
        passwordEnc: 'c2VjcmV0',
      }),
    )

    const loaded = loadLoginRemember()
    expect(loaded).toEqual({ mode: 'account', rememberMe: true, username: 'admin' })
    expect(loaded).not.toHaveProperty('password')

    const raw = localStorage.getItem(LOGIN_REMEMBER_STORAGE_KEY) ?? ''
    expect(raw).not.toContain('passwordEnc')
    expect(raw).not.toContain('c2VjcmV0')
  })

  it('clears stored credentials', () => {
    saveLoginRemember({ mode: 'account', rememberMe: true, username: 'a' })
    clearLoginRemember()
    expect(localStorage.getItem(LOGIN_REMEMBER_STORAGE_KEY)).toBeNull()
    expect(loadLoginRemember()).toBeNull()
  })

  it('returns null for invalid payload', () => {
    localStorage.setItem(LOGIN_REMEMBER_STORAGE_KEY, JSON.stringify({ rememberMe: false }))
    expect(loadLoginRemember()).toBeNull()
  })
})
