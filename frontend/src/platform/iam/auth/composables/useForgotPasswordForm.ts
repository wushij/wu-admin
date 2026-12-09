import { computed, onMounted, onUnmounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance } from 'element-plus'
import {
  checkForgotPassword,
  resetForgotPassword,
  sendForgotPasswordSmsCode,
} from '@/platform/iam/auth/api'
import { sliderVerifyToRequest, type SliderVerifyPayload } from '@/platform/iam/auth/types'
import { getErrorMessage, isErrorToastShown } from '@/shared/http/axiosError'
import { encryptPasswordForTransport } from '@/shared/security/password-crypto'
import { useSiteStore } from '@/shared/site/site.store'

export type ForgotStep = 1 | 2 | 3

export interface ForgotPasswordFormModel {
  username: string
  smsCode: string
  newPassword: string
  confirmPassword: string
}

/**
 * PC 端忘记密码三步找回流程状态机：
 * 1. 校验账号并获取脱敏绑定手机；
 * 2. 滑块人机验证 + 发送/填写 6 位短信验证码；
 * 3. SM2 加密提交新密码并平滑回跳登录页。
 */
export function useForgotPasswordForm() {
  const router = useRouter()

  const sitePlatformName = ref('Admin Platform')
  const sitePlatformSubtitle = ref('统一运维 · 高效管控')
  const smsEnabled = ref(true)

  const step = ref<ForgotStep>(1)
  const loading = ref(false)
  const resetSuccess = ref(false)
  const sendingSms = ref(false)
  const smsCountdown = ref(0)
  const showSliderModal = ref(false)
  const maskedMobile = ref('')
  const minPwdLen = ref(6)

  const formRef = ref<FormInstance | null>(null)
  const formData = reactive<ForgotPasswordFormModel>({
    username: '',
    smsCode: '',
    newPassword: '',
    confirmPassword: '',
  })

  let smsTimer: ReturnType<typeof setInterval> | null = null
  let redirectTimer: ReturnType<typeof setTimeout> | null = null

  const stepSubtitle = computed(() => {
    if (step.value === 1) return '输入您的登录账号，系统将校验绑定的安全手机'
    if (step.value === 2) return '完成安全人机校验并输入手机收到的验证码'
    return '请设置新的高强度登录密码'
  })

  function clearSmsTimer() {
    if (smsTimer) {
      clearInterval(smsTimer)
      smsTimer = null
    }
  }

  function startSmsCountdown(seconds = 60) {
    clearSmsTimer()
    smsCountdown.value = seconds
    smsTimer = setInterval(() => {
      if (smsCountdown.value <= 1) {
        smsCountdown.value = 0
        clearSmsTimer()
      } else {
        smsCountdown.value -= 1
      }
    }, 1000)
  }

  async function loadConfig() {
    try {
      const siteStore = useSiteStore()
      await siteStore.ensureConfigLoaded()
      const config = siteStore.publicConfig
      if (!config) return
      if (config.site?.platformName) sitePlatformName.value = config.site.platformName
      if (config.site?.platformSubtitle) sitePlatformSubtitle.value = config.site.platformSubtitle
      if (config.login) smsEnabled.value = config.login.smsEnabled !== false
      if (config.register?.minPasswordLength) {
        minPwdLen.value = config.register.minPasswordLength
      }
    } catch (error) {
      console.error('加载配置失败', error)
    }
  }

  async function submitUsername() {
    if (loading.value) return
    const username = formData.username.trim()
    if (!username) {
      ElMessage.warning('请输入用户名')
      return
    }
    if (!smsEnabled.value) {
      ElMessage.warning('短信功能未启用，请联系管理员重置密码')
      return
    }
    loading.value = true
    try {
      const res = await checkForgotPassword(username)
      formData.username = username
      maskedMobile.value = res.data?.maskedMobile || ''
      if (res.data?.minPasswordLength) {
        minPwdLen.value = res.data.minPasswordLength
      }
      formData.smsCode = ''
      step.value = 2
    } catch (error) {
      if (!isErrorToastShown(error)) {
        ElMessage.error(getErrorMessage(error) || '账号校验失败，请稍后重试')
      }
    } finally {
      loading.value = false
    }
  }

  function handleSendSms() {
    if (sendingSms.value || smsCountdown.value > 0) return
    if (!smsEnabled.value) {
      ElMessage.warning('短信功能未启用，请联系管理员')
      return
    }
    showSliderModal.value = true
  }

  async function onSliderSuccess(payload: SliderVerifyPayload) {
    if (sendingSms.value || smsCountdown.value > 0) return
    sendingSms.value = true
    try {
      await sendForgotPasswordSmsCode(formData.username.trim(), sliderVerifyToRequest(payload))
      ElMessage.success({
        message: '验证码已发送，请注意查收短信',
        customClass: 'auth-glass-message',
      })
      startSmsCountdown(60)
    } catch (error) {
      if (!isErrorToastShown(error)) {
        ElMessage.error(getErrorMessage(error) || '验证码发送失败，请重试')
      }
    } finally {
      sendingSms.value = false
    }
  }

  function submitSmsStep() {
    const code = formData.smsCode.trim()
    if (!code) {
      ElMessage.warning('请输入短信验证码')
      return
    }
    if (!/^\d{4,6}$/.test(code)) {
      ElMessage.warning('请输入有效的数字验证码')
      return
    }
    formData.smsCode = code
    step.value = 3
  }

  function backToStep(target: ForgotStep) {
    if (loading.value || resetSuccess.value) return
    if (target === 1) {
      clearSmsTimer()
      smsCountdown.value = 0
      formData.smsCode = ''
      formData.newPassword = ''
      formData.confirmPassword = ''
    }
    step.value = target
  }

  async function submitReset() {
    if (loading.value || resetSuccess.value) return
    if (!formData.newPassword || !formData.confirmPassword) {
      ElMessage.warning('请填写新密码和确认密码')
      return
    }
    if (formData.newPassword !== formData.confirmPassword) {
      ElMessage.warning('两次输入的密码不一致')
      return
    }
    if (formData.newPassword.length < minPwdLen.value) {
      ElMessage.warning(`新密码长度不能少于 ${minPwdLen.value} 位`)
      return
    }
    loading.value = true
    try {
      await resetForgotPassword({
        username: formData.username.trim(),
        smsCode: formData.smsCode.trim(),
        // 统一走口令传输加密入口，与登录/注册保持一致
        newPassword: encryptPasswordForTransport(formData.newPassword),
        confirmPassword: encryptPasswordForTransport(formData.confirmPassword),
      })
      resetSuccess.value = true
      ElMessage.success({
        message: '密码已重置，正在返回登录页',
        customClass: 'auth-glass-message',
      })
      if (redirectTimer) clearTimeout(redirectTimer)
      redirectTimer = setTimeout(() => {
        redirectTimer = null
        router.push('/login')
      }, 780)
    } catch (error) {
      if (!isErrorToastShown(error)) {
        ElMessage.error(getErrorMessage(error) || '密码重置失败，请稍后重试')
      }
    } finally {
      loading.value = false
    }
  }

  function goLogin() {
    router.push('/login')
  }

  onMounted(loadConfig)

  onUnmounted(() => {
    clearSmsTimer()
    if (redirectTimer) {
      clearTimeout(redirectTimer)
      redirectTimer = null
    }
  })

  return {
    sitePlatformName,
    sitePlatformSubtitle,
    smsEnabled,
    step,
    stepSubtitle,
    loading,
    resetSuccess,
    sendingSms,
    smsCountdown,
    showSliderModal,
    maskedMobile,
    minPwdLen,
    formRef,
    formData,
    submitUsername,
    handleSendSms,
    onSliderSuccess,
    submitSmsStep,
    backToStep,
    submitReset,
    goLogin,
  }
}
