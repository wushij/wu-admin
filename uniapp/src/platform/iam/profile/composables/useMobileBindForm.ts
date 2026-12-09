import { ref, reactive, computed, watch, onUnmounted } from 'vue'
import { ROUTES } from '@/shared/contracts/routes'
import {
  getProfile,
  sendProfileMobileBindSmsCode,
  bindProfileMobile,
} from '@/shared/iam/profile/api'
import { useAppStore } from '@/shared/site/app.store'
import { logger } from '@/shared/utils/logger'
import { useUserStore } from '@/shared/session/user.store'
import { sliderVerifyToRequest } from '@/platform/iam/shared/slider-captcha'
import type { SliderVerifyPayload } from '@/platform/iam/shared/slider-captcha'
import { safeNavigateBack } from '@/shared/nav/stack/navigate-back'

const PROFILE_URL = ROUTES.IAM.PROFILE

export function maskBoundMobile(mobile?: string) {
  const m = (mobile || '').trim()
  if (!/^1[3-9]\d{9}$/.test(m)) return m || '未绑定'
  return `${m.slice(0, 3)} **** ${m.slice(-4)}`
}

const form = reactive({
  bindMobile: '',
  bindSmsCode: '',
})

const currentMobile = ref('')
const bindSmsCountdown = ref(0)
let bindSmsTimer: ReturnType<typeof setInterval> | null = null
let initialized = false

export function useMobileBindForm() {
  const loading = ref(false)
  const bindingMobile = ref(false)
  const sendingBindSms = ref(false)
  const smsEnabled = ref(false)
  const showSlider = ref(false)
  const fieldErrors = reactive({
    bindMobile: '',
    bindSmsCode: '',
  })

  watch(() => form.bindMobile, () => {
    if (fieldErrors.bindMobile) fieldErrors.bindMobile = ''
  })
  watch(() => form.bindSmsCode, () => {
    if (fieldErrors.bindSmsCode) fieldErrors.bindSmsCode = ''
  })

  const hasBoundMobile = computed(() => /^1[3-9]\d{9}$/.test(currentMobile.value.trim()))
  const pageTitle = computed(() => (hasBoundMobile.value ? '更换手机号' : '绑定手机号'))

  async function load() {
    if (!initialized) {
      loading.value = true
    }
    try {
      // 复用 app store 的公开配置，避免个人中心重复请求 /auth/config
      const appStore = useAppStore()
      const [, profileRes] = await Promise.all([appStore.ensurePublicConfigLoaded(), getProfile()])
      smsEnabled.value = appStore.publicConfig?.login?.smsEnabled === true
      currentMobile.value = profileRes.data?.mobile || ''
      initialized = true
    } catch (e) {
      logger.error(e)
      if (!initialized) {
        uni.showToast({ title: '加载失败', icon: 'none' })
      }
    } finally {
      loading.value = false
    }
  }

  function startBindSmsCountdown() {
    bindSmsCountdown.value = 60
    if (bindSmsTimer) clearInterval(bindSmsTimer)
    bindSmsTimer = setInterval(() => {
      bindSmsCountdown.value -= 1
      if (bindSmsCountdown.value <= 0 && bindSmsTimer) {
        clearInterval(bindSmsTimer)
        bindSmsTimer = null
      }
    }, 1000)
  }

  async function doSendBindSmsCode(slider: { uuid: string; code: string }) {
    const mobile = form.bindMobile.trim()
    if (!/^1[3-9]\d{9}$/.test(mobile)) {
      fieldErrors.bindMobile = '请输入有效的 11 位手机号'
      return
    }
    fieldErrors.bindMobile = ''
    sendingBindSms.value = true
    try {
      await sendProfileMobileBindSmsCode({ mobile, ...slider })
      uni.showToast({ title: '验证码已发送', icon: 'success' })
      startBindSmsCountdown()
    } catch (e) {
      logger.error(e)
    } finally {
      sendingBindSms.value = false
    }
  }

  function sendBindSmsCode() {
    const mobile = form.bindMobile.trim()
    if (!/^1[3-9]\d{9}$/.test(mobile)) {
      fieldErrors.bindMobile = '请输入有效的 11 位手机号'
      return
    }
    fieldErrors.bindMobile = ''
    showSlider.value = true
  }

  async function onSliderSuccess(payload: SliderVerifyPayload) {
    await doSendBindSmsCode(sliderVerifyToRequest(payload))
  }

  async function submit() {
    if (!smsEnabled.value) {
      uni.showToast({ title: '短信功能未启用', icon: 'none' })
      return
    }
    const mobile = form.bindMobile.trim()
    const smsCode = form.bindSmsCode.trim()
    let hasError = false
    if (!/^1[3-9]\d{9}$/.test(mobile)) {
      fieldErrors.bindMobile = mobile ? '请输入有效的 11 位手机号' : '请输入手机号'
      hasError = true
    } else {
      fieldErrors.bindMobile = ''
    }
    if (!smsCode) {
      fieldErrors.bindSmsCode = '请输入短信验证码'
      hasError = true
    } else {
      fieldErrors.bindSmsCode = ''
    }
    if (hasError) return
    bindingMobile.value = true
    const isChange = hasBoundMobile.value
    try {
      await bindProfileMobile({ mobile, smsCode })
      form.bindMobile = ''
      form.bindSmsCode = ''
      bindSmsCountdown.value = 0
      if (bindSmsTimer) {
        clearInterval(bindSmsTimer)
        bindSmsTimer = null
      }
      await useUserStore().getUserInfo().catch((e) => logger.warn('同步用户信息失败', e))
      uni.showToast({
        title: isChange ? '手机号已更换' : '绑定成功',
        icon: 'success',
      })
      setTimeout(() => {
        safeNavigateBack(PROFILE_URL)
      }, 400)
    } catch (e) {
      logger.error(e)
    } finally {
      bindingMobile.value = false
    }
  }

  onUnmounted(() => {
    if (bindSmsTimer) clearInterval(bindSmsTimer)
  })

  return {
    loading,
    bindingMobile,
    sendingBindSms,
    bindSmsCountdown,
    smsEnabled,
    currentMobile,
    form,
    fieldErrors,
    hasBoundMobile,
    pageTitle,
    showSlider,
    load,
    sendBindSmsCode,
    onSliderSuccess,
    submit,
  }
}
