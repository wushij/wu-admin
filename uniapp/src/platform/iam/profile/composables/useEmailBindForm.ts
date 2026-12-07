import { ref, reactive, computed, watch } from 'vue'
import { ROUTES } from '@/shared/contracts/routes'
import { getProfile, sendProfileEmailBindCode, bindProfileEmail } from '@/shared/iam/profile/api'
import { logger } from '@/shared/utils/logger'
import { useUserStore } from '@/shared/session/user.store'
import { safeNavigateBack } from '@/shared/nav/stack/navigate-back'

const PROFILE_URL = ROUTES.IAM.PROFILE

export function maskBoundEmail(email?: string) {
  const e = (email || '').trim()
  if (!e) return '未绑定'
  const [name, domain] = e.split('@')
  if (!domain) return e
  if (name.length <= 2) return `${name.slice(0, 1)}****@${domain}`
  return `${name.slice(0, 2)}****@${domain}`
}

const form = reactive({
  bindEmail: '',
  bindEmailCode: '',
})

const currentEmail = ref('')
const emailCodeCountdown = ref(0)
let countdownTimer: ReturnType<typeof setInterval> | null = null
let initialized = false

export function useEmailBindForm() {
  const loading = ref(false)
  const bindingEmail = ref(false)
  const sendingEmailCode = ref(false)
  const fieldErrors = reactive({
    bindEmail: '',
    bindEmailCode: '',
  })

  watch(() => form.bindEmail, () => {
    if (fieldErrors.bindEmail) fieldErrors.bindEmail = ''
  })
  watch(() => form.bindEmailCode, () => {
    if (fieldErrors.bindEmailCode) fieldErrors.bindEmailCode = ''
  })

  const hasBoundEmail = computed(() => /^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}$/.test(currentEmail.value))
  const pageTitle = computed(() => (hasBoundEmail.value ? '更换邮箱' : '绑定邮箱'))

  function startCountdown() {
    emailCodeCountdown.value = 60
    if (countdownTimer) clearInterval(countdownTimer)
    countdownTimer = setInterval(() => {
      emailCodeCountdown.value -= 1
      if (emailCodeCountdown.value <= 0) {
        if (countdownTimer) clearInterval(countdownTimer)
        countdownTimer = null
      }
    }, 1000)
  }

  async function load() {
    if (!initialized) {
      loading.value = true
    }
    try {
      const res = await getProfile()
      currentEmail.value = res.data?.email || ''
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

  async function sendEmailBindCodeAction() {
    const email = form.bindEmail.trim()
    if (!email) {
      fieldErrors.bindEmail = '请输入新邮箱地址'
      return
    }
    if (!/^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}$/.test(email)) {
      fieldErrors.bindEmail = '邮箱格式不正确，请检查后重试'
      return
    }
    if (hasBoundEmail.value && email === currentEmail.value) {
      fieldErrors.bindEmail = '新邮箱不能与当前绑定邮箱相同'
      return
    }
    fieldErrors.bindEmail = ''

    sendingEmailCode.value = true
    try {
      await sendProfileEmailBindCode({ email })
      uni.showToast({ title: '验证码已发送至新邮箱', icon: 'success' })
      startCountdown()
    } catch (e) {
      logger.error(e)
    } finally {
      sendingEmailCode.value = false
    }
  }

  async function submit() {
    const email = form.bindEmail.trim()
    const code = form.bindEmailCode.trim()
    let hasError = false
    if (!email) {
      fieldErrors.bindEmail = '请输入邮箱地址'
      hasError = true
    } else if (!/^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\.[a-zA-Z]{2,}$/.test(email)) {
      fieldErrors.bindEmail = '邮箱格式不正确，请检查后重试'
      hasError = true
    } else {
      fieldErrors.bindEmail = ''
    }
    if (!code) {
      fieldErrors.bindEmailCode = '请输入 6 位邮箱验证码'
      hasError = true
    } else {
      fieldErrors.bindEmailCode = ''
    }
    if (hasError) return

    bindingEmail.value = true
    try {
      await bindProfileEmail({ email, code })
      uni.showToast({ title: hasBoundEmail.value ? '邮箱更换成功' : '邮箱绑定成功', icon: 'success' })
      form.bindEmail = ''
      form.bindEmailCode = ''
      emailCodeCountdown.value = 0
      if (countdownTimer) {
        clearInterval(countdownTimer)
        countdownTimer = null
      }
      await useUserStore().getUserInfo().catch((e) => logger.warn('同步用户信息失败', e))
      setTimeout(() => {
        safeNavigateBack(PROFILE_URL)
      }, 400)
    } catch (e) {
      logger.error(e)
    } finally {
      bindingEmail.value = false
    }
  }

  return {
    loading,
    bindingEmail,
    sendingEmailCode,
    emailCodeCountdown,
    currentEmail,
    form,
    fieldErrors,
    hasBoundEmail,
    pageTitle,
    load,
    sendEmailBindCodeAction,
    submit,
  }
}
