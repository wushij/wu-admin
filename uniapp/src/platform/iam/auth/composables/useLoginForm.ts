import { ref, reactive, computed, onUnmounted } from 'vue'
import { ROUTES } from '@/shared/contracts/routes'
import { useUserStore } from '@/shared/session/user.store'
import { useAppStore } from '@/shared/site/app.store'
import { getCaptcha, sendSmsCode, sendEmailCode } from '@/platform/iam/auth/api'
import type { LoginForm } from '@/shared/session/types'
import { sliderVerifyToRequest } from '@/platform/iam/shared/slider-captcha'
import type { SliderVerifyPayload } from '@/platform/iam/shared/slider-captcha'
import {
  clearLoginRemember,
  loadLoginRemember,
  saveLoginRemember,
} from '@/platform/iam/auth/utils/loginRemember'
import { toCaptchaDataUrl } from '@/platform/iam/auth/utils/captcha'
import { navigateToRegister } from '@/platform/iam/auth/utils/auth-route'
import { logger } from '@/shared/utils/logger'
import { encryptSm2 } from '@/shared/security/crypto'
import { showAuthToast } from '@/platform/iam/auth/composables/useAuthToast'
import { toastLocalError } from '@/shared/http/error'
import { emitAppEvent } from '@/shared/contracts/events'

type CaptchaMode = 'image' | 'slider'
type LoginMode = 'account' | 'sms' | 'email'
type SliderPurpose = 'login' | 'sms' | 'email'

export function useLoginForm() {
  const userStore = useUserStore()
  const appStore = useAppStore()

  const captchaEnabled = ref(true)
  const captchaType = ref<CaptchaMode>('image')
  const smsLoginEnabled = ref(false)
  const smsLoginSliderCaptchaEnabled = ref(false)
  const emailLoginEnabled = ref(false)
  const emailLoginSliderCaptchaEnabled = ref(false)
  const loginMode = ref<LoginMode>('account')
  const smsEnabled = ref(true)
  const emailEnabled = ref(true)
  const rememberMeEnabled = ref(true)
  const registerEnabled = ref(true)
  const showSliderModal = ref(false)
  const sliderPurpose = ref<SliderPurpose>('login')

  const captchaImg = ref('')
  const captchaUuid = ref('')

  const loading = ref(false)
  const loginSuccess = ref(false)
  const sendingSms = ref(false)
  const sendingEmail = ref(false)
  const smsCountdown = ref(0)
  const emailCountdown = ref(0)
  let smsTimer: ReturnType<typeof setInterval> | null = null
  let emailTimer: ReturnType<typeof setInterval> | null = null
  let redirectTimer: ReturnType<typeof setTimeout> | null = null

  const formData = reactive({
    username: '',
    password: '',
    phone: '',
    email: '',
    code: '',
    rememberMe: false,
  })

  const showLoginModeSwitch = computed(
    () => (smsLoginEnabled.value && smsEnabled.value) || (emailLoginEnabled.value && emailEnabled.value),
  )

  function parseCaptchaMode(value: string | undefined): CaptchaMode {
    return value === 'slider' ? 'slider' : 'image'
  }

  function switchLoginMode(mode: LoginMode) {
    loginMode.value = mode
    formData.phone = ''
    formData.email = ''
    formData.code = ''
  }

  async function loadConfig() {
    try {
      // 复用 app store 已加载的公开配置，避免登录页再发一次 /auth/config
      const appStore = useAppStore()
      await appStore.ensurePublicConfigLoaded()
      const config = appStore.publicConfig
      const login = config?.login
      const register = config?.register
      captchaEnabled.value = login?.captchaEnabled !== false
      captchaType.value = parseCaptchaMode(login?.captchaType)
      smsLoginEnabled.value = !!login?.smsLoginEnabled
      smsLoginSliderCaptchaEnabled.value = !!login?.smsLoginSliderCaptchaEnabled
      emailLoginEnabled.value = login?.emailLoginEnabled === true && login?.emailEnabled !== false
      emailLoginSliderCaptchaEnabled.value = !!login?.emailLoginSliderCaptchaEnabled
      smsEnabled.value = login?.smsEnabled !== false
      emailEnabled.value = login?.emailEnabled !== false
      rememberMeEnabled.value = login?.rememberMe !== false
      registerEnabled.value = register?.enabled !== false
    } catch {
      /* 使用默认值 */
    }
  }

  async function refreshCaptcha() {
    if (!captchaEnabled.value || captchaType.value === 'slider') return
    try {
      const res = await getCaptcha('login')
      captchaUuid.value = res.data.uuid
      captchaImg.value = toCaptchaDataUrl(res.data.img || res.data.image)
    } catch {
      captchaImg.value = ''
    }
  }

  function restoreRemember() {
    const saved = loadLoginRemember()
    if (!saved) return
    if (saved.mode === 'account' || saved.mode === 'sms' || saved.mode === 'email') {
      loginMode.value = saved.mode as LoginMode
    }
    formData.rememberMe = true
    // 只回填账号：口令不落本地存储，必须由用户每次输入
    if (saved.username) formData.username = saved.username
    if (saved.phone) formData.phone = saved.phone
  }

  function persistRemember() {
    if (!formData.rememberMe) {
      clearLoginRemember()
      return
    }
    if (loginMode.value === 'account') {
      saveLoginRemember({
        mode: 'account',
        rememberMe: true,
        username: formData.username,
      })
    } else if (loginMode.value === 'sms') {
      saveLoginRemember({
        mode: 'sms',
        rememberMe: true,
        phone: formData.phone,
      })
    } else {
      clearLoginRemember()
    }
  }

  function openSlider(purpose: SliderPurpose) {
    sliderPurpose.value = purpose
    showSliderModal.value = true
  }

  async function onSliderSuccess(payload: SliderVerifyPayload) {
    const slider = sliderVerifyToRequest(payload)
    if (sliderPurpose.value === 'sms') {
      await doSendSms(slider)
      return
    }
    if (sliderPurpose.value === 'email') {
      await doSendEmail(slider)
      return
    }
    await submitLogin(slider)
  }

  async function doSendSms(slider?: { uuid: string; code: string }) {
    if (sendingSms.value || smsCountdown.value > 0) return
    const phone = formData.phone.trim()
    if (!phone) {
      showAuthToast('请输入手机号', 'warning')
      return
    }
    if (!/^1[3-9]\d{9}$/.test(phone)) {
      showAuthToast('请输入正确的手机号', 'warning')
      return
    }
    if (!smsEnabled.value) {
      showAuthToast('短信功能未启用', 'warning')
      return
    }
    sendingSms.value = true
    try {
      await sendSmsCode(formData.phone, slider)
      showAuthToast('验证码已发送', 'success')
      smsCountdown.value = 60
      smsTimer = setInterval(() => {
        smsCountdown.value -= 1
        if (smsCountdown.value <= 0 && smsTimer) {
          clearInterval(smsTimer)
          smsTimer = null
        }
      }, 1000)
    } catch (e) {
      logger.error(e)
    } finally {
      sendingSms.value = false
    }
  }

  async function handleSendSms() {
    const phone = formData.phone.trim()
    if (!phone) {
      showAuthToast('请输入手机号', 'warning')
      return
    }
    if (!/^1[3-9]\d{9}$/.test(phone)) {
      showAuthToast('请输入正确的手机号', 'warning')
      return
    }
    if (!smsEnabled.value) {
      showAuthToast('短信功能未启用', 'warning')
      return
    }
    if (smsLoginSliderCaptchaEnabled.value) {
      openSlider('sms')
      return
    }
    await doSendSms()
  }

  async function doSendEmail(slider?: { uuid: string; code: string }) {
    if (sendingEmail.value || emailCountdown.value > 0) return
    const email = formData.email.trim()
    if (!email) {
      showAuthToast('请输入邮箱地址', 'warning')
      return
    }
    if (!/^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}$/.test(email)) {
      showAuthToast('请输入正确的邮箱地址', 'warning')
      return
    }
    if (!emailEnabled.value) {
      showAuthToast('邮件功能未启用', 'warning')
      return
    }
    sendingEmail.value = true
    try {
      await sendEmailCode(formData.email, slider)
      showAuthToast('验证码已发送', 'success')
      emailCountdown.value = 60
      emailTimer = setInterval(() => {
        emailCountdown.value -= 1
        if (emailCountdown.value <= 0 && emailTimer) {
          clearInterval(emailTimer)
          emailTimer = null
        }
      }, 1000)
    } catch (e) {
      logger.error(e)
    } finally {
      sendingEmail.value = false
    }
  }

  async function handleSendEmail() {
    const email = formData.email.trim()
    if (!email) {
      showAuthToast('请输入邮箱地址', 'warning')
      return
    }
    if (!/^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}$/.test(email)) {
      showAuthToast('请输入正确的邮箱地址', 'warning')
      return
    }
    if (!emailEnabled.value) {
      showAuthToast('邮件功能未启用', 'warning')
      return
    }
    if (emailLoginSliderCaptchaEnabled.value) {
      openSlider('email')
      return
    }
    await doSendEmail()
  }

  function validateForm(): boolean {
    if (loginMode.value === 'account') {
      if (!formData.username.trim()) {
        showAuthToast('请输入用户名', 'warning')
        return false
      }
      if (!formData.password) {
        showAuthToast('请输入密码', 'warning')
        return false
      }
    } else if (loginMode.value === 'sms') {
      if (!formData.phone.trim()) {
        showAuthToast('请输入手机号', 'warning')
        return false
      }
      if (!/^1[3-9]\d{9}$/.test(formData.phone.trim())) {
        showAuthToast('请输入正确的手机号', 'warning')
        return false
      }
      if (!formData.code.trim()) {
        showAuthToast('请输入短信验证码', 'warning')
        return false
      }
    } else if (loginMode.value === 'email') {
      if (!formData.email.trim()) {
        showAuthToast('请输入邮箱地址', 'warning')
        return false
      }
      if (!/^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}$/.test(formData.email.trim())) {
        showAuthToast('请输入正确的邮箱地址', 'warning')
        return false
      }
      if (!formData.code.trim()) {
        showAuthToast('请输入邮箱验证码', 'warning')
        return false
      }
    }
    return true
  }

  async function submitLogin(sliderCaptcha?: { uuid: string; code: string }) {
    if (loading.value || loginSuccess.value) return
    if (!validateForm()) return
    loading.value = true
    try {
      const loginData: LoginForm = {
        rememberMe: formData.rememberMe,
      }
      if (loginMode.value === 'account') {
        loginData.loginType = 'account'
        loginData.username = formData.username.trim()
        loginData.password = encryptSm2(formData.password)
        if (captchaEnabled.value) {
          if (captchaType.value === 'slider') {
            if (!sliderCaptcha) return
            loginData.uuid = sliderCaptcha.uuid
            loginData.code = sliderCaptcha.code
          } else {
            loginData.uuid = captchaUuid.value
            loginData.code = formData.code
          }
        }
      } else if (loginMode.value === 'sms') {
        loginData.loginType = 'sms'
        loginData.phone = formData.phone
        loginData.code = formData.code
      } else if (loginMode.value === 'email') {
        loginData.loginType = 'email'
        loginData.email = formData.email
        loginData.emailCode = formData.code
      }

      await userStore.loginAction(loginData)
      await userStore.getUserInfo()
      emitAppEvent('auth:login')
      persistRemember()
      // 与 PC 端对齐：进入成功对勾缩圆动画并展示顶部毛玻璃提示，预留足够时长看清收拢与打勾后再跳转
      loginSuccess.value = true
      showAuthToast('登录成功', 'success')
      redirectTimer = setTimeout(() => {
        redirectTimer = null
        uni.switchTab({ url: ROUTES.TABS.HOME })
      }, 780)
    } catch (e) {
      logger.error(e)
      // 网络错误与业务错误已由 http 层统一提示（并打标记）；
      // 这里只补「本地抛出」的异常（如口令加密失败），且跳过已提示过的错误避免重复弹窗
      toastLocalError(e)
      if (captchaEnabled.value && captchaType.value === 'image') {
        await refreshCaptcha()
      }
    } finally {
      loading.value = false
    }
  }

  async function handleSubmit() {
    if (loading.value || loginSuccess.value) return
    if (loginMode.value === 'account' && captchaEnabled.value && captchaType.value === 'slider') {
      openSlider('login')
      return
    }
    await submitLogin()
  }

  function goRegister() {
    navigateToRegister()
  }

  function goForgotPassword() {
    uni.navigateTo({ url: ROUTES.AUTH.FORGOT_PASSWORD })
  }

  onUnmounted(() => {
    if (smsTimer) clearInterval(smsTimer)
    if (emailTimer) clearInterval(emailTimer)
    if (redirectTimer) clearTimeout(redirectTimer)
  })

  return {
    appStore,
    captchaEnabled,
    captchaType,
    smsLoginEnabled,
    emailLoginEnabled,
    loginMode,
    rememberMeEnabled,
    registerEnabled,
    showSliderModal,
    sliderPurpose,
    captchaImg,
    formData,
    loading,
    loginSuccess,
    sendingSms,
    sendingEmail,
    smsCountdown,
    emailCountdown,
    smsEnabled,
    emailEnabled,
    showLoginModeSwitch,
    loadConfig,
    refreshCaptcha,
    restoreRemember,
    switchLoginMode,
    handleSendSms,
    handleSendEmail,
    handleSubmit,
    onSliderSuccess,
    goRegister,
    goForgotPassword,
  }
}
