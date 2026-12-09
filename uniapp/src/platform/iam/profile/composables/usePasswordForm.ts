import { ref, reactive, computed, watch, onMounted, onUnmounted } from 'vue'
import { useAppStore } from '@/shared/site/app.store'
import {
  getProfile, changePassword, sendProfilePasswordSmsCode, resetPasswordBySms,
  sendProfilePasswordEmailCode, resetPasswordByEmail,
} from '@/shared/iam/profile/api'
import { sliderVerifyToRequest } from '@/platform/iam/shared/slider-captcha'
import type { SliderVerifyPayload } from '@/platform/iam/shared/slider-captcha'
import { logger } from '@/shared/utils/logger'
import { encryptSm2 } from '@/shared/security/crypto'
import { toastLocalError } from '@/shared/http/error'

type SecurityMode = 'password' | 'sms' | 'email'

export function usePasswordForm() {
  const saving = ref(false)
  const sendingSms = ref(false)
  const sendingEmail = ref(false)
  const smsCountdown = ref(0)
  const emailCountdown = ref(0)
  const mode = ref<SecurityMode>('password')
  const smsEnabled = ref(false)
  const hasMobile = ref(false)
  const hasEmail = ref(false)
  const maskedMobile = ref('')
  const maskedEmail = ref('')
  const minPwdLen = ref(6)
  const showSlider = ref(false)

  const form = reactive({
    oldPassword: '',
    newPassword: '',
    confirmPassword: '',
  })

  const smsForm = reactive({
    smsCode: '',
    newPassword: '',
    confirmPassword: '',
  })

  const emailForm = reactive({
    emailCode: '',
    newPassword: '',
    confirmPassword: '',
  })

  const fieldErrors = reactive({
    oldPassword: '',
    code: '',
    newPassword: '',
    confirmPassword: '',
  })

  function clearFieldErrors() {
    fieldErrors.oldPassword = ''
    fieldErrors.code = ''
    fieldErrors.newPassword = ''
    fieldErrors.confirmPassword = ''
  }

  watch(() => form.oldPassword, () => {
    if (fieldErrors.oldPassword) fieldErrors.oldPassword = ''
  })
  watch([() => form.newPassword, () => smsForm.newPassword, () => emailForm.newPassword], () => {
    if (fieldErrors.newPassword) fieldErrors.newPassword = ''
  })
  watch([() => form.confirmPassword, () => smsForm.confirmPassword, () => emailForm.confirmPassword], () => {
    if (fieldErrors.confirmPassword) fieldErrors.confirmPassword = ''
  })
  watch([() => smsForm.smsCode, () => emailForm.emailCode], () => {
    if (fieldErrors.code) fieldErrors.code = ''
  })

  let smsTimer: ReturnType<typeof setInterval> | null = null
  let emailTimer: ReturnType<typeof setInterval> | null = null

  const canUseSmsReset = computed(() => smsEnabled.value && hasMobile.value)
  const canUseEmailReset = computed(() => hasEmail.value)

  function maskMobile(mobile?: string) {
    if (!mobile || mobile.length < 7) return mobile || ''
    return `${mobile.slice(0, 3)}****${mobile.slice(-4)}`
  }

  function maskEmail(email?: string) {
    if (!email || !email.includes('@')) return email || ''
    const [name, domain] = email.split('@')
    if (name.length <= 2) return `${name.slice(0, 1)}****@${domain}`
    return `${name.slice(0, 2)}****@${domain}`
  }

  function openSmsModeFromQuery(queryMode?: string) {
    if (queryMode === 'sms') mode.value = 'sms'
    else if (queryMode === 'email') mode.value = 'email'
  }

  async function loadContext() {
    try {
      // 复用 app store 的公开配置，避免个人中心重复请求 /auth/config
      const appStore = useAppStore()
      const [, profileRes] = await Promise.all([appStore.ensurePublicConfigLoaded(), getProfile()])
      smsEnabled.value = appStore.publicConfig?.login?.smsEnabled !== false
      const profile = profileRes.data
      hasMobile.value = !!profile.mobile?.trim()
      hasEmail.value = !!profile.email?.trim()
      maskedMobile.value = maskMobile(profile.mobile)
      maskedEmail.value = maskEmail(profile.email)
      minPwdLen.value = profile.minPasswordLength || 6
    } catch {
      /* 非关键 */
    }
  }

  function resetPasswordForm() {
    form.oldPassword = ''
    form.newPassword = ''
    form.confirmPassword = ''
  }

  function resetSmsForm() {
    smsForm.smsCode = ''
    smsForm.newPassword = ''
    smsForm.confirmPassword = ''
  }

  function resetEmailForm() {
    emailForm.emailCode = ''
    emailForm.newPassword = ''
    emailForm.confirmPassword = ''
  }

  function openSmsMode() {
    if (!canUseSmsReset.value) {
      uni.showToast({ title: '请先绑定手机号', icon: 'none' })
      return
    }
    mode.value = 'sms'
    clearFieldErrors()
    resetPasswordForm()
  }

  function openEmailMode() {
    if (!canUseEmailReset.value) {
      uni.showToast({ title: '请先绑定邮箱', icon: 'none' })
      return
    }
    mode.value = 'email'
    clearFieldErrors()
    resetPasswordForm()
  }

  function closeSmsMode() {
    mode.value = 'password'
    clearFieldErrors()
    resetSmsForm()
  }

  function closeEmailMode() {
    mode.value = 'password'
    clearFieldErrors()
    resetEmailForm()
  }

  function validatePwd(newPassword: string, confirmPassword: string) {
    let ok = true
    if (!newPassword) {
      fieldErrors.newPassword = '请输入新密码'
      ok = false
    } else if (newPassword.length < minPwdLen.value) {
      fieldErrors.newPassword = `新密码长度至少 ${minPwdLen.value} 位`
      ok = false
    } else {
      fieldErrors.newPassword = ''
    }
    if (!confirmPassword) {
      fieldErrors.confirmPassword = '请再次确认新密码'
      ok = false
    } else if (newPassword && newPassword !== confirmPassword) {
      fieldErrors.confirmPassword = '两次输入的密码不一致'
      ok = false
    } else {
      fieldErrors.confirmPassword = ''
    }
    return ok
  }

  async function submit() {
    let ok = true
    if (!form.oldPassword) {
      fieldErrors.oldPassword = '请输入原密码'
      ok = false
    } else {
      fieldErrors.oldPassword = ''
    }
    if (!validatePwd(form.newPassword, form.confirmPassword)) ok = false
    if (!ok) return
    saving.value = true
    try {
      // 与登录/注册保持一致：口令走 SM2 传输加密（后端解密后校验）
      await changePassword({
        oldPassword: encryptSm2(form.oldPassword),
        newPassword: encryptSm2(form.newPassword),
        confirmPassword: encryptSm2(form.confirmPassword),
      })
      uni.showToast({ title: '修改成功', icon: 'success' })
      resetPasswordForm()
      setTimeout(() => uni.navigateBack(), 500)
    } catch (e) {
      logger.error(e)
      // 网络错误已由 http 层统一提示；本地错误（如口令加密失败）在这里补提示
      toastLocalError(e)
    } finally {
      saving.value = false
    }
  }

  async function doSendSmsCode(slider: { uuid: string; code: string }) {
    if (sendingSms.value || smsCountdown.value > 0) return
    sendingSms.value = true
    try {
      await sendProfilePasswordSmsCode(slider)
      uni.showToast({ title: '验证码已发送', icon: 'success' })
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

  function sendSmsCode() {
    showSlider.value = true
  }

  async function sendEmailCode() {
    if (!canUseEmailReset.value || sendingEmail.value || emailCountdown.value > 0) return
    sendingEmail.value = true
    try {
      await sendProfilePasswordEmailCode()
      uni.showToast({ title: '验证码已发送至邮箱', icon: 'success' })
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

  async function onSliderSuccess(payload: SliderVerifyPayload) {
    await doSendSmsCode(sliderVerifyToRequest(payload))
  }

  async function submitSmsReset() {
    let ok = true
    if (!smsForm.smsCode.trim()) {
      fieldErrors.code = '请输入短信验证码'
      ok = false
    } else {
      fieldErrors.code = ''
    }
    if (!validatePwd(smsForm.newPassword, smsForm.confirmPassword)) ok = false
    if (!ok) return
    saving.value = true
    try {
      await resetPasswordBySms({
        ...smsForm,
        newPassword: encryptSm2(smsForm.newPassword),
        confirmPassword: encryptSm2(smsForm.confirmPassword),
      })
      uni.showToast({ title: '密码已重置', icon: 'success' })
      resetSmsForm()
      setTimeout(() => uni.navigateBack(), 500)
    } catch (e) {
      logger.error(e)
      // 网络错误已由 http 层统一提示；本地错误（如口令加密失败）在这里补提示
      toastLocalError(e)
    } finally {
      saving.value = false
    }
  }

  async function submitEmailReset() {
    let ok = true
    if (!emailForm.emailCode.trim()) {
      fieldErrors.code = '请输入邮箱验证码'
      ok = false
    } else {
      fieldErrors.code = ''
    }
    if (!validatePwd(emailForm.newPassword, emailForm.confirmPassword)) ok = false
    if (!ok) return
    saving.value = true
    try {
      await resetPasswordByEmail({
        ...emailForm,
        newPassword: encryptSm2(emailForm.newPassword),
        confirmPassword: encryptSm2(emailForm.confirmPassword),
      })
      uni.showToast({ title: '密码已重置', icon: 'success' })
      resetEmailForm()
      setTimeout(() => uni.navigateBack(), 500)
    } catch (e) {
      logger.error(e)
      // 网络错误已由 http 层统一提示；本地错误（如口令加密失败）在这里补提示
      toastLocalError(e)
    } finally {
      saving.value = false
    }
  }

  onMounted(loadContext)

  onUnmounted(() => {
    if (smsTimer) clearInterval(smsTimer)
    if (emailTimer) clearInterval(emailTimer)
  })

  return {
    saving,
    sendingSms,
    sendingEmail,
    smsCountdown,
    emailCountdown,
    mode,
    form,
    smsForm,
    emailForm,
    fieldErrors,
    canUseSmsReset,
    canUseEmailReset,
    maskedMobile,
    maskedEmail,
    minPwdLen,
    showSlider,
    submit,
    sendSmsCode,
    sendEmailCode,
    onSliderSuccess,
    submitSmsReset,
    submitEmailReset,
    openSmsMode,
    openEmailMode,
    openSmsModeFromQuery,
    closeSmsMode,
    closeEmailMode,
    resetPasswordForm,
    resetSmsForm,
    resetEmailForm,
  }
}
