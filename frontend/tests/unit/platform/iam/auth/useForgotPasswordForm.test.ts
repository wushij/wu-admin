import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

const {
  mockSuccess,
  mockError,
  mockWarning,
  mockRouterPush,
  mockCheckForgotPassword,
  mockSendForgotSms,
  mockResetForgotPassword,
} = vi.hoisted(() => ({
  mockSuccess: vi.fn(),
  mockError: vi.fn(),
  mockWarning: vi.fn(),
  mockRouterPush: vi.fn(),
  mockCheckForgotPassword: vi.fn(),
  mockSendForgotSms: vi.fn(),
  mockResetForgotPassword: vi.fn(),
}))

vi.mock('element-plus', async () => {
  const actual = await vi.importActual<typeof import('element-plus')>('element-plus')
  return {
    ...actual,
    ElMessage: {
      warning: mockWarning,
      success: mockSuccess,
      error: mockError,
    },
  }
})

vi.mock('vue-router', () => ({
  useRouter: () => ({
    push: mockRouterPush,
  }),
}))

vi.mock('@/platform/iam/auth/api', () => ({
  checkForgotPassword: mockCheckForgotPassword,
  sendForgotPasswordSmsCode: mockSendForgotSms,
  resetForgotPassword: mockResetForgotPassword,
}))

import { setSecurityConfig } from '@/shared/security/security-config'
import { useForgotPasswordForm } from '@/platform/iam/auth/composables/useForgotPasswordForm'

describe('useForgotPasswordForm 三步找回密码状态机', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.useFakeTimers()
    setSecurityConfig({ sm2EncryptEnabled: false, sm2PublicKey: undefined })
    mockSuccess.mockClear()
    mockError.mockClear()
    mockWarning.mockClear()
    mockRouterPush.mockReset().mockResolvedValue(undefined)
    mockCheckForgotPassword.mockReset()
    mockSendForgotSms.mockReset()
    mockResetForgotPassword.mockReset()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('三步找回流程完整推进并在成功后跳转登录页', async () => {
    mockCheckForgotPassword.mockResolvedValue({
      code: 200,
      data: { maskedMobile: '138****0000', minPasswordLength: 8 },
    })
    mockSendForgotSms.mockResolvedValue({ code: 200, data: true })
    mockResetForgotPassword.mockResolvedValue({ code: 200, data: true })

    const {
      step,
      maskedMobile,
      minPwdLen,
      smsCountdown,
      showSliderModal,
      resetSuccess,
      formData,
      submitUsername,
      handleSendSms,
      onSliderSuccess,
      submitSmsStep,
      submitReset,
    } = useForgotPasswordForm()

    // Step 1: 空用户名拦截
    await submitUsername()
    expect(mockWarning).toHaveBeenCalledWith('请输入用户名')
    expect(step.value).toBe(1)

    // Step 1 -> Step 2
    formData.username = '  alice  '
    await submitUsername()
    expect(mockCheckForgotPassword).toHaveBeenCalledWith('alice')
    expect(maskedMobile.value).toBe('138****0000')
    expect(minPwdLen.value).toBe(8)
    expect(step.value).toBe(2)

    // Step 2: 触发滑块并发送短信
    handleSendSms()
    expect(showSliderModal.value).toBe(true)
    await onSliderSuccess({ token: 'ticket_1', offsetX: 120 })
    expect(mockSendForgotSms).toHaveBeenCalledWith('alice', { uuid: 'ticket_1', code: '120' })
    expect(smsCountdown.value).toBe(60)

    // Step 2 -> Step 3
    formData.smsCode = '654321'
    submitSmsStep()
    expect(step.value).toBe(3)

    // Step 3: 长度不足校验
    formData.newPassword = '123'
    formData.confirmPassword = '123'
    await submitReset()
    expect(mockWarning).toHaveBeenCalledWith('新密码长度不能少于 8 位')
    expect(mockResetForgotPassword).not.toHaveBeenCalled()

    // Step 3: 重置成功并跳转登录页
    formData.newPassword = 'NewPassword@2026'
    formData.confirmPassword = 'NewPassword@2026'
    await submitReset()
    expect(mockResetForgotPassword).toHaveBeenCalledWith({
      username: 'alice',
      smsCode: '654321',
      newPassword: 'NewPassword@2026',
      confirmPassword: 'NewPassword@2026',
    })
    expect(resetSuccess.value).toBe(true)

    vi.advanceTimersByTime(800)
    expect(mockRouterPush).toHaveBeenCalledWith('/login')
  })
})
