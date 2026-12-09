import { beforeEach, describe, expect, it } from 'vitest'
import {
  LOGIN_REMEMBER_STORAGE_KEY,
  clearLoginRemember,
  loadLoginRemember,
  saveLoginRemember,
} from '@/platform/iam/auth/utils/loginRemember'

describe('platform/iam/auth/utils/loginRemember', () => {
  beforeEach(() => {
    clearLoginRemember()
  })

  it('保存账号后能读回，且不包含口令', () => {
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
    const raw = String(uni.getStorageSync(LOGIN_REMEMBER_STORAGE_KEY) ?? '')
    expect(raw).not.toContain('password')
    expect(raw).not.toContain('passwordEnc')
  })

  it('读取时抹掉历史版本遗留的口令', () => {
    uni.setStorageSync(
      LOGIN_REMEMBER_STORAGE_KEY,
      JSON.stringify({
        mode: 'account',
        rememberMe: true,
        username: 'admin',
        passwordEnc: 'c2VjcmV0',
      }),
    )

    const saved = loadLoginRemember()
    expect(saved).toEqual({ mode: 'account', rememberMe: true, username: 'admin' })
    expect(saved).not.toHaveProperty('password')

    const raw = String(uni.getStorageSync(LOGIN_REMEMBER_STORAGE_KEY) ?? '')
    expect(raw).not.toContain('passwordEnc')
    expect(raw).not.toContain('c2VjcmV0')
  })

  it('保存短信模式不包含密码字段', () => {
    saveLoginRemember({ mode: 'sms', rememberMe: true, phone: '13800138000' })
    const saved = loadLoginRemember()
    expect(saved?.phone).toBe('13800138000')
    expect(saved).not.toHaveProperty('password')
  })

  it('清除后返回 null', () => {
    saveLoginRemember({ mode: 'account', rememberMe: true, username: 'admin' })
    clearLoginRemember()
    expect(loadLoginRemember()).toBeNull()
  })
})
