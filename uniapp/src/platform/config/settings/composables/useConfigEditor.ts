import { ref, reactive, computed } from 'vue'
import { getConfigGroup, updateConfigGroup } from '@/platform/config/settings/api'
import { getRoleList, getUserList, type RoleVO, type UserVO } from '@/platform/iam'
import { usePaymentRecords } from '@/business/payment'
import { useAppStore } from '@/shared/site/app.store'
import { scrubMaskedSecrets } from '@/platform/config/settings/utils/secret'
import { useStorageConfig } from './useStorageConfig'
import { useConfigChannelTests } from './useConfigChannelTests'
import {
  AI_DEFAULTS,
  CONFIG_DEFAULTS_MAP,
  EMAIL_DEFAULTS,
  FILE_DEFAULTS,
  GROUP_CODES,
  LOGIN_DEFAULTS,
  PAYMENT_DEFAULTS,
  RATE_DEFAULTS,
  REGISTER_DEFAULTS,
  SECURITY_DEFAULTS,
  SESSION_DEFAULTS,
  SITE_DEFAULTS,
  SMS_DEFAULTS,
  THIRD_DEFAULTS,
  cloneConfig as clone,
  mergeLoadedConfig,
  normalizeGroup,
  parseJsonObject,
} from '@/platform/config/settings/utils/config-defaults'
import type {
  ConfigGroupCode,
  AiAdminConfig,
  EmailAdminConfig,
  FileStorageConfig,
  LoginAdminConfig,
  PaymentConfig,
  RateLimitConfig,
  RegisterAdminConfig,
  SecurityAdminConfig,
  SessionAdminConfig,
  SiteAdminConfig,
  SmsAdminConfig,
  ThirdPartyConfig,
} from '@/platform/config/settings/types'

export function useConfigEditor() {
  const appStore = useAppStore()
  const loading = ref(false)
  const saving = ref(false)
  const roleOptions = ref<RoleVO[]>([])
  const userOptions = ref<UserVO[]>([])
  const paymentRecords = usePaymentRecords()
  const platformMaxFileMb = 500
  const secretConfigured = reactive<Record<string, boolean>>({})

  const siteDraft = reactive<SiteAdminConfig>({ ...SITE_DEFAULTS })
  const sessionDraft = reactive<SessionAdminConfig>({ ...SESSION_DEFAULTS })
  const securityDraft = reactive<SecurityAdminConfig>({ ...SECURITY_DEFAULTS })
  const loginDraft = reactive<LoginAdminConfig>({ ...LOGIN_DEFAULTS })
  const registerDraft = reactive<RegisterAdminConfig>({ ...REGISTER_DEFAULTS })
  const smsDraft = reactive<SmsAdminConfig>({ ...SMS_DEFAULTS })
  const emailDraft = reactive<EmailAdminConfig>({ ...EMAIL_DEFAULTS })
  const fileDraft = reactive<FileStorageConfig>({ ...FILE_DEFAULTS })
  const rateDraft = reactive<RateLimitConfig>({ ...RATE_DEFAULTS })
  const aiDraft = reactive<AiAdminConfig>(clone(AI_DEFAULTS))
  const thirdDraft = reactive<ThirdPartyConfig>(clone(THIRD_DEFAULTS))
  const paymentDraft = reactive<PaymentConfig>(clone(PAYMENT_DEFAULTS))

  const savedSnapshot = reactive<Record<ConfigGroupCode, unknown>>({
    site: clone(SITE_DEFAULTS),
    session: clone(SESSION_DEFAULTS),
    security: clone(SECURITY_DEFAULTS),
    login: clone(LOGIN_DEFAULTS),
    register: clone(REGISTER_DEFAULTS),
    sms: clone(SMS_DEFAULTS),
    email: clone(EMAIL_DEFAULTS),
    file: clone(FILE_DEFAULTS),
    rateLimit: clone(RATE_DEFAULTS),
    thirdParty: clone(THIRD_DEFAULTS),
    payment: clone(PAYMENT_DEFAULTS),
    ai: clone(AI_DEFAULTS),
  })

  const drafts = {
    site: siteDraft,
    session: sessionDraft,
    security: securityDraft,
    login: loginDraft,
    register: registerDraft,
    sms: smsDraft,
    email: emailDraft,
    file: fileDraft,
    rateLimit: rateDraft,
    thirdParty: thirdDraft,
    payment: paymentDraft,
    ai: aiDraft,
  } as const

  const captchaTypeOptions = [
    { label: '图片', value: 'image' },
    { label: '滑块', value: 'slider' },
  ]
  const providerOptions = [
    { label: '阿里云', value: 'aliyunAuth' },
    { label: '腾讯云', value: 'tencent' },
  ]
  const smsTemplateOptions = [
    { label: '100001 登录/注册', value: '100001' },
    { label: '100002 修改绑定手机号', value: '100002' },
    { label: '100003 重置密码', value: '100003' },
    { label: '100004 绑定新手机号', value: '100004' },
    { label: '100005 验证绑定手机号', value: '100005' },
  ]
  const alipaySignOptions = [
    { label: 'RSA2', value: 'RSA2' },
    { label: 'RSA', value: 'RSA' },
  ]
  const alipayGatewayOptions = [
    { label: '正式环境', value: 'https://openapi.alipay.com/gateway.do' },
    { label: '沙箱环境', value: 'https://openapi-sandbox.dl.alipaydev.com/gateway.do' },
  ]

  const forbidConcurrentLogin = computed({
    get: () => !securityDraft.isConcurrent,
    set: (v: boolean) => { securityDraft.isConcurrent = !v },
  })

  const {
    storageForm,
    storageEngine,
    storageActiveType,
    storageHealthy,
    storageLoading,
    storageSaving,
    storageTesting,
    syncStorageToFileDraft,
    loadStorageConfig,
    testStorageConnection,
    saveStorageConfig,
  } = useStorageConfig({ fileDraft, savedSnapshot, secretConfigured })

  const isDirty = computed(() =>
    GROUP_CODES.some((code) => {
      const normalizedDraft = normalizeGroup(code, clone(drafts[code]))
      const normalizedSaved = normalizeGroup(code, clone(savedSnapshot[code]))
      return JSON.stringify(normalizedDraft) !== JSON.stringify(normalizedSaved)
    }),
  )

  const channelTests = useConfigChannelTests({ isDirty, smsDraft, paymentRecords })

  async function load() {
    loading.value = true
    try {
      const configResults = await Promise.allSettled(GROUP_CODES.map((code) => getConfigGroup(code)))
      GROUP_CODES.forEach((code, i) => {
        const res = configResults[i]
        const raw = res.status === 'fulfilled' ? res.value.data?.configValue : undefined
        for (const key of Object.keys(secretConfigured)) {
          if (key === code || key.startsWith(`${code}.`) || key.startsWith(`${code}[`)) {
            delete secretConfigured[key]
          }
        }
        const cleanJson = scrubMaskedSecrets(parseJsonObject(raw), code, secretConfigured) as Record<string, unknown>
        const merged = mergeLoadedConfig(code, cleanJson, CONFIG_DEFAULTS_MAP[code])
        Object.assign(drafts[code], merged)
        savedSnapshot[code] = clone(merged)
      })
      try {
        const roleRes = await getRoleList({ status: 1 })
        roleOptions.value = roleRes.data || []
      } catch {
        roleOptions.value = []
      }
      try {
        const userRes = await getUserList()
        userOptions.value = (userRes.data || []).filter((u) => u.status !== 0)
      } catch {
        userOptions.value = []
      }
      channelTests.testSmsTemplate.value = smsDraft.templateVerifyCode || '100001'
      await loadStorageConfig()
      savedSnapshot.file = clone(drafts.file)
      await channelTests.loadRecentSmsLogs()
    } finally {
      loading.value = false
    }
  }

  async function saveGroup(code: ConfigGroupCode, title: string) {
    saving.value = true
    try {
      const payload = normalizeGroup(code, clone(drafts[code]))
      await updateConfigGroup(code, JSON.stringify(payload))
      Object.assign(drafts[code], payload as object)
      savedSnapshot[code] = clone(payload)
      void appStore.loadPublicConfig().catch(() => {})
      uni.showToast({ title: `${title}已保存`, icon: 'success' })
    } finally {
      saving.value = false
    }
  }

  async function saveAll() {
    if (!siteDraft.platformName?.trim()) {
      uni.showToast({ title: '请填写平台名称', icon: 'none' })
      return
    }
    // 存储表单是独立编辑的，保存前先同步回 file 分组
    syncStorageToFileDraft()
    if (!isDirty.value) {
      uni.showToast({ title: '暂无修改', icon: 'none' })
      return
    }
    saving.value = true
    try {
      for (const code of GROUP_CODES) {
        const payload = normalizeGroup(code, clone(drafts[code]))
        const savedNormalized = normalizeGroup(code, clone(savedSnapshot[code]))
        // 只提交真正变化的配置分组，避免未修改的 file 分组被反复写库和做远程连通性测试
        if (JSON.stringify(payload) === JSON.stringify(savedNormalized)) {
          continue
        }
        await updateConfigGroup(code, JSON.stringify(payload))
        Object.assign(drafts[code], payload)
        savedSnapshot[code] = clone(payload)
      }
      await Promise.all([appStore.loadPublicConfig().catch(() => {})])
      uni.showToast({ title: '配置已全部保存', icon: 'success' })
    } finally {
      saving.value = false
    }
  }

  function resetAll() {
    for (const code of GROUP_CODES) {
      Object.assign(drafts[code], clone(savedSnapshot[code]) as object)
    }
    void loadStorageConfig().then(() => {
      savedSnapshot.file = clone(drafts.file)
    })
    uni.showToast({ title: '已恢复为上次保存', icon: 'none' })
  }

  return {
    loading,
    saving,
    platformMaxFileMb,
    storageForm,
    storageEngine,
    storageActiveType,
    storageHealthy,
    storageLoading,
    storageSaving,
    storageTesting,
    isDirty,
    forbidConcurrentLogin,
    secretConfigured,
    siteDraft,
    sessionDraft,
    securityDraft,
    loginDraft,
    registerDraft,
    smsDraft,
    emailDraft,
    fileDraft,
    rateDraft,
    thirdDraft,
    paymentDraft,
    aiDraft,
    savedSnapshot,
    roleOptions,
    userOptions,
    paymentRecords,
    captchaTypeOptions,
    providerOptions,
    smsTemplateOptions,
    alipaySignOptions,
    alipayGatewayOptions,
    load,
    saveAll,
    resetAll,
    loadStorageConfig,
    testStorageConnection,
    saveStorageConfig,
    saveSite: () => saveGroup('site', '站点配置'),
    saveSession: () => saveGroup('session', '会话配置'),
    saveSecurity: () => saveGroup('security', '安全配置'),
    saveFile: () => saveGroup('file', '文件配置'),
    saveRateLimit: () => saveGroup('rateLimit', '限流配置'),
    saveThirdParty: () => saveGroup('thirdParty', '第三方配置'),
    savePayment: () => saveGroup('payment', '支付配置'),
    saveAi: () => saveGroup('ai', 'AI 助手配置'),
    saveLogin: () => saveGroup('login', '登录配置'),
    saveRegister: () => saveGroup('register', '注册配置'),
    saveSms: () => saveGroup('sms', '短信配置'),
    ...channelTests,
  }
}
