import { beforeEach, describe, expect, it } from 'vitest'
import {
  clearLoginRemember,
  loadLoginRemember,
  saveLoginRemember,
} from '@/platform/iam/auth/utils/loginRemember'

describe('platform/iam/auth/utils/loginRemember', () => {
  beforeEach(() => {
    clearLoginRemember()
  })

  it('保存账号模式后能完整读回', () => {
    saveLoginRemember({
      mode: 'account',
      rememberMe: true,
      username: 'admin',
      password: 'P@ssw0rd',
    })

    const saved = loadLoginRemember()
    expect(saved).toEqual({
      mode: 'account',
      rememberMe: true,
      username: 'admin',
      password: 'P@ssw0rd',
    })
  })

  it('保存短信模式不包含密码字段', () => {
    saveLoginRemember({ mode: 'sms', rememberMe: true, phone: '13800138000' })
    const saved = loadLoginRemember()
    expect(saved?.phone).toBe('13800138000')
    expect(saved?.password).toBeUndefined()
  })

  it('清除后返回 null', () => {
    saveLoginRemember({ mode: 'account', rememberMe: true, username: 'admin' })
    clearLoginRemember()
    expect(loadLoginRemember()).toBeNull()
  })
})
