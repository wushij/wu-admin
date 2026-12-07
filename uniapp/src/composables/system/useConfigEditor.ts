import { ref, reactive, computed, watch, onUnmounted } from 'vue'
import {
  getConfigGroup,
  updateConfigGroup,
  getStorageConfig,
  updateStorageConfig,
  testStorageConfig,
  testSms,
  testEmail,
  testPayment,
  getPayOrderStatus,
  getRecentPayOrders,
  syncPayOrder,
  refundPayOrder,
  getRecentSmsLogs,
  getSmsLogs,
  getRecentEmailLogs,
} from '@/api/system/config'
import { getRoleList } from '@/api/system/role'
import { getUserList } from '@/api/system/user'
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
  SmsLogRecord,
  EmailLogRecord,
  PayOrderRecord,
  StorageConfigDTO,
  StorageConfigVO,
  StorageEngineType,
  ThirdPartyConfig,
} from '@/types/config-types'
import type { RoleVO } from '@/types/system'
import type { UserVO } from '@/types/user'

const GROUP_CODES: ConfigGroupCode[] = [
  'site', 'session', 'file', 'rateLimit', 'login', 'register', 'thirdParty', 'payment', 'sms', 'email', 'security', 'ai',
]

const SITE_DEFAULTS: SiteAdminConfig = {
  platformName: 'Admin Platform',
  platformSubtitle: '统一运维 · 高效管控',
  loginWelcome: 'Welcome',
  registerTitle: 'Sign Up',
  copyright: '',
  icpEnabled: false,
  icpNumber: '',
  icpUrl: 'https://beian.miit.gov.cn',
}

const SESSION_DEFAULTS: SessionAdminConfig = { tokenExpireHours: 24, sessionSignExpireHours: 24 }
const SECURITY_DEFAULTS: SecurityAdminConfig = {
  disableDevtool: false,
  isConcurrent: false,
  sm2EncryptEnabled: true,
  sm4EncryptEnabled: true,
  sm2SignEnabled: true,
  sm3SignEnabled: true,
  timestampEnabled: true,
  nonceEnabled: true,
  riskEnabled: true,
  riskWindowMinutes: 60,
  riskNoticeScore: 30,
  riskWarnScore: 50,
  riskChallengeScore: 70,
  riskBlockScore: 90,
  riskBanScore: 120,
  riskBlockSeconds: 3600,
  riskBanSeconds: 86400,
  riskChallengeEnabled: false,
  riskBehaviorEnabled: true,
  riskPageScanThreshold: 8,
  riskExportThreshold: 5,
  riskAlertWebhook: '',
  honeypotEnabled: false,
  honeypotRiskDelta: 80,
  honeypotBlockSeconds: 86400,
  honeypotTarpitMs: 300,
}
const LOGIN_DEFAULTS: LoginAdminConfig = {
  captchaEnabled: true,
  captchaType: 'image',
  smsLoginEnabled: false,
  smsLoginSliderCaptchaEnabled: false,
  emailLoginEnabled: false,
  emailLoginSliderCaptchaEnabled: false,
  rememberMe: true,
  maxRetryCount: 5,
  maxRetryCountIp: 20,
  lockTime: 10,
}
const REGISTER_DEFAULTS: RegisterAdminConfig = {
  enabled: true,
  captchaEnabled: true,
  captchaType: 'image',
  defaultRoleCode: 'user',
  needAudit: false,
  minPasswordLength: 6,
  auditorUserIds: [],
}
const SMS_DEFAULTS: SmsAdminConfig = {
  enabled: false,
  provider: 'aliyunAuth',
  accessKeyId: '',
  accessKeySecret: '',
  signName: '',
  tencentAppId: '',
  templateVerifyCode: '100001',
  templateModifyPhone: '100002',
  templateResetPassword: '100003',
  templateBindPhone: '100004',
  templateVerifyBindPhone: '100005',
  schemeName: '',
  codeExpireMinutes: 5,
}
const EMAIL_DEFAULTS: EmailAdminConfig = {
  enabled: true,
  provider: 'qq',
  host: 'smtp.qq.com',
  port: 465,
  username: '',
  password: '',
  fromName: 'wu-admin 系统团队',
  authEnabled: true,
  securityType: 'SSL',
  connectionTimeoutMs: 5000,
  timeoutMs: 5000,
  writeTimeoutMs: 5000,
  encoding: 'UTF-8',
  debug: false,
  codeExpireMinutes: 5,
  codeLength: 6,
  dailyLimitPerEmail: 20,
  sendIntervalSeconds: 60,
}
const FILE_DEFAULTS: FileStorageConfig = {
  type: 'local',
  localPath: './data/uploads',
  localDomain: '',
  minioDomain: '',
  minioEndpoint: 'http://127.0.0.1:9000',
  minioAccessKey: '',
  minioBucket: 'wu-admin',
  cosRegion: 'ap-guangzhou',
  cosBucket: '',
  cosSecretId: '',
  cosDomain: '',
  ossEndpoint: 'oss-cn-hangzhou.aliyuncs.com',
  ossBucket: '',
  ossAccessKeyId: '',
  ossDomain: '',
  maxSizeMb: 50,
  allowedExtensions:
    'jpg,jpeg,png,gif,webp,bmp,svg,pdf,doc,docx,xls,xlsx,ppt,pptx,txt,md,json,xml,zip,rar,mp4,mp3,wav,avi,mov',
}
const STORAGE_FORM_DEFAULTS: StorageConfigVO & {
  minioSecretKey?: string
  cosSecretKey?: string
  ossAccessKeySecret?: string
} = {
  type: 'local',
  localPath: './data/uploads',
  localDomain: '',
  minioDomain: '',
  minioEndpoint: 'http://127.0.0.1:9000',
  minioAccessKey: '',
  minioSecretKey: '',
  minioBucket: 'wu-admin',
  minioSecretKeyConfigured: false,
  cosRegion: 'ap-guangzhou',
  cosBucket: '',
  cosSecretId: '',
  cosSecretKey: '',
  cosDomain: '',
  cosSecretKeyConfigured: false,
  ossEndpoint: 'oss-cn-hangzhou.aliyuncs.com',
  ossBucket: '',
  ossAccessKeyId: '',
  ossAccessKeySecret: '',
  ossDomain: '',
  ossAccessKeySecretConfigured: false,
  maxSizeMb: 50,
  allowedExtensions: FILE_DEFAULTS.allowedExtensions,
  activeType: 'local',
  activeBucket: '',
  healthy: true,
}
const RATE_DEFAULTS: RateLimitConfig = {
  captchaPerIpMinute: 40,
  loginPerIpMinute: 30,
  registerPerIpMinute: 10,
  smsPerIpMinute: 5,
  smsSendIntervalSeconds: 60,
  smsPerPhoneDaily: 10,
  smsPerIpDaily: 30,
  aiChatPerUserMinute: 8,
  apiPerIpMinute: 240,
  authPerIpMinute: 60,
  filesPerIpMinute: 600,
}
const AI_DEFAULTS: AiAdminConfig = {
  assistantEnabled: true,
  globalKnowledge: '',
  answerScope: 'focus',
  tokensPerUserDaily: 100000,
  roleTokenQuotas: [],
}
const THIRD_DEFAULTS: ThirdPartyConfig = {
  wechat: { enabled: false, appId: '', appSecret: '' },
  alipay: { enabled: false, appId: '', privateKey: '', publicKey: '' },
  github: { enabled: false, clientId: '', clientSecret: '' },
  google: { enabled: false, clientId: '', clientSecret: '', redirectUri: '' },
}
const PAYMENT_DEFAULTS: PaymentConfig = {
  wechatPay: {
    enabled: false,
    mchId: '',
    appId: '',
    apiV3Key: '',
    privateKey: '',
    certSerialNo: '',
    publicKeyId: '',
    publicKey: '',
    notifyUrl: '',
  },
  alipay: {
    enabled: false,
    appId: '',
    privateKey: '',
    publicKey: '',
    signType: 'RSA2',
    gatewayUrl: 'https://openapi.alipay.com/gateway.do',
    notifyUrl: '',
    returnUrl: '',
  },
}

function clone<T>(data: T): T {
  return JSON.parse(JSON.stringify(data)) as T
}

function parseConfig<T>(raw?: string, defaults?: T): T {
  try {
    return { ...(defaults as object), ...JSON.parse(raw || '{}') } as T
  } catch {
    return clone(defaults as T)
  }
}

function normalizeLogin(payload: LoginAdminConfig): LoginAdminConfig {
  let result = payload.captchaEnabled ? payload : { ...payload, captchaType: 'image' }
  if (!result.smsLoginEnabled) result = { ...result, smsLoginSliderCaptchaEnabled: false }
  if (result.maxRetryCountIp === undefined) result = { ...result, maxRetryCountIp: 20 }
  return result
}

function normalizeRegisterAuditorIds(ids: unknown): number[] {
  if (!Array.isArray(ids)) return []
  return [...new Set(ids.map(Number).filter((id) => Number.isFinite(id) && id > 0))]
}

function normalizeRegister(payload: RegisterAdminConfig): RegisterAdminConfig {
  const base = payload.captchaEnabled ? payload : { ...payload, captchaType: 'image' }
  return { ...base, auditorUserIds: normalizeRegisterAuditorIds(base.auditorUserIds) }
}

function normalizeSms(payload: SmsAdminConfig): SmsAdminConfig {
  const sms = { ...payload }
  if ((sms.provider as string) === 'aliyun') sms.provider = 'aliyunAuth'
  if (!sms.codeExpireMinutes) sms.codeExpireMinutes = 5
  if (sms.provider === 'aliyunAuth') {
    if (!sms.templateVerifyCode) sms.templateVerifyCode = '100001'
    if (!sms.templateModifyPhone) sms.templateModifyPhone = '100002'
    if (!sms.templateResetPassword) sms.templateResetPassword = '100003'
    if (!sms.templateBindPhone) sms.templateBindPhone = '100004'
    if (!sms.templateVerifyBindPhone) sms.templateVerifyBindPhone = '100005'
  }
  return sms
}

function normalizeGroup<K extends ConfigGroupCode>(code: K, payload: unknown): unknown {
  if (code === 'login') return normalizeLogin(payload as LoginAdminConfig)
  if (code === 'register') return normalizeRegister(payload as RegisterAdminConfig)
  if (code === 'sms') return normalizeSms(payload as SmsAdminConfig)
  return payload
}

function mergeLoadedConfig<K extends ConfigGroupCode>(code: K, raw: string | undefined, defaults: unknown) {
  let merged = parseConfig(raw, defaults)
  if (code === 'login') {
    const login = merged as LoginAdminConfig
    if (login.captchaType === 'sms') {
      login.smsLoginEnabled = true
      login.captchaType = 'image'
    }
    if (login.smsLoginEnabled === undefined) login.smsLoginEnabled = false
    if (login.smsLoginSliderCaptchaEnabled === undefined) login.smsLoginSliderCaptchaEnabled = false
    if (login.maxRetryCountIp === undefined) login.maxRetryCountIp = 20
    merged = login
  }
  if (code === 'sms') merged = normalizeSms(merged as SmsAdminConfig)
  if (code === 'rateLimit') {
    const rl = merged as RateLimitConfig
    if (rl.smsPerIpMinute === undefined) rl.smsPerIpMinute = 5
    if (rl.smsSendIntervalSeconds === undefined) rl.smsSendIntervalSeconds = 60
    if (rl.smsPerPhoneDaily === undefined) rl.smsPerPhoneDaily = 10
    if (rl.smsPerIpDaily === undefined) rl.smsPerIpDaily = 30
    if (rl.aiChatPerUserMinute === undefined) rl.aiChatPerUserMinute = 8
    merged = rl
  }
  if (code === 'ai') {
    const ai = merged as AiAdminConfig
    if (ai.assistantEnabled === undefined) ai.assistantEnabled = true
    if (ai.answerScope !== 'open') ai.answerScope = 'focus'
    if (typeof ai.tokensPerUserDaily !== 'number') ai.tokensPerUserDaily = 100000
    ai.roleTokenQuotas = Array.isArray(ai.roleTokenQuotas)
      ? ai.roleTokenQuotas
          .filter((q) => q && Number(q.roleId) > 0)
          .map((q) => ({ roleId: Number(q.roleId), tokensDaily: Number(q.tokensDaily) || 0 }))
      : []
    merged = ai
  }
  if (code === 'register') {
    merged = normalizeRegister(merged as RegisterAdminConfig)
  }
  if (code === 'payment') {
    const pay = merged as PaymentConfig
    pay.wechatPay = { ...PAYMENT_DEFAULTS.wechatPay, ...(pay.wechatPay || {}) }
    pay.alipay = { ...PAYMENT_DEFAULTS.alipay, ...(pay.alipay || {}) }
    merged = pay
  }
  return merged
}

export function useConfigEditor() {
  const loading = ref(false)
  const saving = ref(false)
  const smsTesting = ref(false)
  const paymentTesting = ref(false)
  const roleOptions = ref<RoleVO[]>([])
  const userOptions = ref<UserVO[]>([])
  const testSmsPhone = ref('')
  const testSmsTemplate = ref('100001')
  const recentSmsLogs = ref<SmsLogRecord[]>([])
  const recentEmailLogs = ref<EmailLogRecord[]>([])
  const recentPayOrders = ref<PayOrderRecord[]>([])
  const paySyncingOrderNo = ref('')
  const smsLogsExpanded = ref(false)
  const smsLogsLoading = ref(false)
  const smsLogsList = ref<SmsLogRecord[]>([])
  const smsLogsTotal = ref(0)
  const smsLogsPage = ref(1)
  const smsLogsPhone = ref('')
  const smsLogsStatus = ref<number | null>(null)

  const showPaymentModal = ref(false)
  const payOrderStatus = ref('PENDING')
  const payStatusRefreshing = ref(false)
  const paymentResult = reactive({
    type: '' as 'wechat' | 'alipay' | '',
    orderNo: '',
    qrcode: '',
    payUrl: '',
  })
  let payPollTimer: ReturnType<typeof setInterval> | null = null

  const platformMaxFileMb = 500

  const storageForm = reactive({ ...STORAGE_FORM_DEFAULTS })
  const storageEngine = ref<StorageEngineType>('local')
  const storageActiveType = ref<StorageEngineType>('local')
  const storageHealthy = ref(true)
  const storageLoading = ref(false)
  const storageSaving = ref(false)
  const storageTesting = ref(false)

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

  /** 把存储引擎表单同步回 file 配置分组，确保「保存全部」不会丢掉存储配置 */
  function syncStorageToFileDraft() {
    fileDraft.type = storageEngine.value
    fileDraft.localPath = storageForm.localPath
    fileDraft.localDomain = storageForm.localDomain
    fileDraft.minioDomain = storageForm.minioDomain
    fileDraft.minioEndpoint = storageForm.minioEndpoint
    fileDraft.minioAccessKey = storageForm.minioAccessKey
    if (storageForm.minioSecretKey) fileDraft.minioSecretKey = storageForm.minioSecretKey
    fileDraft.minioBucket = storageForm.minioBucket
    fileDraft.cosRegion = storageForm.cosRegion
    fileDraft.cosBucket = storageForm.cosBucket
    fileDraft.cosSecretId = storageForm.cosSecretId
    if (storageForm.cosSecretKey) fileDraft.cosSecretKey = storageForm.cosSecretKey
    fileDraft.cosDomain = storageForm.cosDomain
    fileDraft.ossEndpoint = storageForm.ossEndpoint
    fileDraft.ossBucket = storageForm.ossBucket
    fileDraft.ossAccessKeyId = storageForm.ossAccessKeyId
    if (storageForm.ossAccessKeySecret) fileDraft.ossAccessKeySecret = storageForm.ossAccessKeySecret
    fileDraft.ossDomain = storageForm.ossDomain
  }

  function buildStorageDto(): StorageConfigDTO {
    return {
      type: storageEngine.value,
      localPath: storageForm.localPath,
      localDomain: storageForm.localDomain,
      minioDomain: storageForm.minioDomain,
      minioEndpoint: storageForm.minioEndpoint,
      minioAccessKey: storageForm.minioAccessKey,
      minioSecretKey: storageForm.minioSecretKey,
      minioBucket: storageForm.minioBucket,
      cosRegion: storageForm.cosRegion,
      cosBucket: storageForm.cosBucket,
      cosSecretId: storageForm.cosSecretId,
      cosSecretKey: storageForm.cosSecretKey,
      cosDomain: storageForm.cosDomain,
      ossEndpoint: storageForm.ossEndpoint,
      ossBucket: storageForm.ossBucket,
      ossAccessKeyId: storageForm.ossAccessKeyId,
      ossAccessKeySecret: storageForm.ossAccessKeySecret,
      ossDomain: storageForm.ossDomain,
      maxSizeMb: fileDraft.maxSizeMb,
      allowedExtensions: fileDraft.allowedExtensions,
    }
  }

  async function loadStorageConfig() {
    storageLoading.value = true
    try {
      const res = await getStorageConfig()
      const data = res.data
      if (!data) return
      Object.assign(storageForm, data)
      // 后端不会回传密钥明文，留空表示保持原密钥
      storageForm.minioSecretKey = ''
      storageForm.cosSecretKey = ''
      storageForm.ossAccessKeySecret = ''
      storageEngine.value = data.type || data.activeType || 'local'
      storageActiveType.value = data.activeType || data.type || 'local'
      storageHealthy.value = !!data.healthy
      syncStorageToFileDraft()
    } catch {
      /* 全局错误处理已提示 */
    } finally {
      storageLoading.value = false
    }
  }

  async function testStorageConnection() {
    storageTesting.value = true
    try {
      await testStorageConfig(buildStorageDto())
      uni.showToast({ title: '连通性测试通过', icon: 'success' })
      if (storageEngine.value === storageActiveType.value) {
        storageHealthy.value = true
      }
    } catch {
      if (storageEngine.value === storageActiveType.value) {
        storageHealthy.value = false
      }
    } finally {
      storageTesting.value = false
    }
  }

  async function saveStorageConfig() {
    storageSaving.value = true
    try {
      await updateStorageConfig(buildStorageDto())
      uni.showToast({ title: '存储引擎已保存并热切换', icon: 'success' })
      await loadStorageConfig()
      savedSnapshot.file = clone(drafts.file)
    } catch {
      /* 全局错误处理已提示 */
    } finally {
      storageSaving.value = false
    }
  }

  watch(
    () => ({ ...storageForm, selectedEngine: storageEngine.value }),
    () => syncStorageToFileDraft(),
    { deep: true },
  )

  const isDirty = computed(() =>
    GROUP_CODES.some((code) => {
      const normalizedDraft = normalizeGroup(code, clone(drafts[code]))
      const normalizedSaved = normalizeGroup(code, clone(savedSnapshot[code]))
      return JSON.stringify(normalizedDraft) !== JSON.stringify(normalizedSaved)
    }),
  )

  async function load() {
    loading.value = true
    try {
      const defaultsMap: Record<ConfigGroupCode, unknown> = {
        site: SITE_DEFAULTS,
        session: SESSION_DEFAULTS,
        security: SECURITY_DEFAULTS,
        login: LOGIN_DEFAULTS,
        register: REGISTER_DEFAULTS,
        sms: SMS_DEFAULTS,
        email: EMAIL_DEFAULTS,
        file: FILE_DEFAULTS,
        rateLimit: RATE_DEFAULTS,
        thirdParty: THIRD_DEFAULTS,
        payment: PAYMENT_DEFAULTS,
        ai: AI_DEFAULTS,
      }
      const configResults = await Promise.allSettled(GROUP_CODES.map((code) => getConfigGroup(code)))
      GROUP_CODES.forEach((code, i) => {
        const res = configResults[i]
        const raw = res.status === 'fulfilled' ? res.value.data?.configValue : undefined
        const merged = mergeLoadedConfig(code, raw, defaultsMap[code])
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
      testSmsTemplate.value = smsDraft.templateVerifyCode || '100001'
      await loadStorageConfig()
      savedSnapshot.file = clone(drafts.file)
      await loadRecentSmsLogs()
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

  const saveSite = () => saveGroup('site', '站点配置')
  const saveSession = () => saveGroup('session', '会话配置')
  const saveSecurity = () => saveGroup('security', '安全配置')
  const saveFile = () => saveGroup('file', '文件配置')
  const saveRateLimit = () => saveGroup('rateLimit', '限流配置')
  const saveThirdParty = () => saveGroup('thirdParty', '第三方配置')
  const savePayment = () => saveGroup('payment', '支付配置')
  const saveAi = () => saveGroup('ai', 'AI 助手配置')
  const saveLogin = () => saveGroup('login', '登录配置')
  const saveRegister = () => saveGroup('register', '注册配置')
  const saveSms = () => saveGroup('sms', '短信配置')

  function smsStatusText(status?: number) {
    if (status === 1) return '成功'
    if (status === 2) return '失败'
    return '发送中'
  }

  async function loadRecentSmsLogs() {
    try {
      const res = await getRecentSmsLogs(5)
      recentSmsLogs.value = res.data || []
    } catch {
      recentSmsLogs.value = []
    }
  }

  async function loadSmsLogs(append = false) {
    smsLogsLoading.value = true
    try {
      const res = await getSmsLogs({
        page: smsLogsPage.value,
        size: 10,
        phone: smsLogsPhone.value.trim() || undefined,
        status: smsLogsStatus.value,
      })
      const rows = res.data?.list || []
      smsLogsList.value = append ? [...smsLogsList.value, ...rows] : rows
      smsLogsTotal.value = res.data?.total || 0
    } finally {
      smsLogsLoading.value = false
    }
  }

  async function openSmsLogs() {
    uni.navigateTo({ url: '/pages-sub/system/config/sms-logs' })
  }

  async function sendTestSms() {
    if (isDirty.value) {
      uni.showToast({ title: '请先保存短信配置', icon: 'none' })
      return
    }
    const phone = testSmsPhone.value.trim()
    if (!/^1\d{10}$/.test(phone)) {
      uni.showToast({ title: '请输入 11 位手机号', icon: 'none' })
      return
    }
    smsTesting.value = true
    try {
      const templateCode = smsDraft.provider === 'aliyunAuth' ? testSmsTemplate.value : undefined
      await testSms(phone, templateCode)
      uni.showToast({ title: '测试短信已发送', icon: 'success' })
      await loadRecentSmsLogs()
    } finally {
      smsTesting.value = false
    }
  }

  function stopPayPolling() {
    if (payPollTimer) {
      clearInterval(payPollTimer)
      payPollTimer = null
    }
  }

  async function pollPayOrderStatus(manual = false) {
    if (!paymentResult.orderNo) return
    if (manual) payStatusRefreshing.value = true
    try {
      const res = await getPayOrderStatus(paymentResult.orderNo)
      payOrderStatus.value = res.data?.status || 'PENDING'
      if (payOrderStatus.value !== 'PENDING') {
        stopPayPolling()
        void loadRecentPayOrders()
        if (payOrderStatus.value === 'PAID') {
          uni.showToast({ title: '支付成功', icon: 'success' })
        }
      } else if (manual) {
        uni.showToast({ title: '尚未支付成功', icon: 'none' })
      }
    } finally {
      payStatusRefreshing.value = false
    }
  }

  watch(showPaymentModal, (visible) => {
    stopPayPolling()
    if (visible) {
      payOrderStatus.value = 'PENDING'
      pollPayOrderStatus()
      payPollTimer = setInterval(() => pollPayOrderStatus(), 2000)
    }
  })

  onUnmounted(stopPayPolling)

  async function sendTestPayment(type: 'wechat' | 'alipay') {
    if (isDirty.value) {
      uni.showToast({ title: '请先保存支付配置', icon: 'none' })
      return
    }
    paymentTesting.value = true
    try {
      const res = await testPayment(type)
      paymentResult.type = type
      paymentResult.orderNo = res.data?.orderNo || ''
      paymentResult.qrcode = res.data?.qrcode || ''
      paymentResult.payUrl = res.data?.payUrl || ''
      showPaymentModal.value = true
      void loadRecentPayOrders()
    } finally {
      paymentTesting.value = false
    }
  }

  const emailTesting = ref(false)
  const testEmailTo = ref('')

  function emailStatusText(status?: number) {
    if (status === 1) return '成功'
    if (status === 2) return '失败'
    return '发送中'
  }

  async function loadRecentEmailLogs() {
    try {
      const res = await getRecentEmailLogs(5)
      recentEmailLogs.value = res.data || []
    } catch {
      recentEmailLogs.value = []
    }
  }

  async function openEmailLogs() {
    uni.navigateTo({ url: '/pages-sub/system/config/email-logs' })
  }

  async function sendTestEmailAction() {
    if (isDirty.value) {
      uni.showToast({ title: '请先保存邮件配置', icon: 'none' })
      return
    }
    const toEmail = testEmailTo.value.trim()
    if (!toEmail || !toEmail.includes('@')) {
      uni.showToast({ title: '请输入正确的接收邮箱', icon: 'none' })
      return
    }
    emailTesting.value = true
    try {
      await testEmail(toEmail)
      uni.showToast({ title: '测试邮件已发送，请查收', icon: 'success' })
      await loadRecentEmailLogs()
    } finally {
      emailTesting.value = false
    }
  }

  async function loadRecentPayOrders() {
    try {
      const res = await getRecentPayOrders(6)
      recentPayOrders.value = res.data || []
    } catch {
      recentPayOrders.value = []
    }
  }

  async function syncPayOrderAction(order: PayOrderRecord) {
    if (!order?.orderNo) return
    paySyncingOrderNo.value = order.orderNo
    try {
      const res = await syncPayOrder(order.orderNo)
      await loadRecentPayOrders()
      uni.showToast({ title: `当前状态：${res.data?.status || '未知'}`, icon: 'none' })
    } finally {
      paySyncingOrderNo.value = ''
    }
  }

  async function refundPayOrderAction(order: PayOrderRecord) {
    if (!order?.orderNo) return
    const res = await refundPayOrder(order.orderNo, {
      refundAmount: order.refundableAmount || order.amount || '0.01',
      reason: '移动端发起测试订单原路退款',
    })
    await loadRecentPayOrders()
    uni.showToast({
      title: res.data?.status === 'SUCCESS' ? '原路退款成功' : '已提交退款处理中',
      icon: res.data?.status === 'SUCCESS' ? 'success' : 'none',
    })
  }

  function closePaymentModal() {
    showPaymentModal.value = false
  }

  return {
    loading,
    saving,
    smsTesting,
    emailTesting,
    testEmailTo,
    paymentTesting,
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
    testSmsPhone,
    testSmsTemplate,
    recentSmsLogs,
    recentEmailLogs,
    recentPayOrders,
    paySyncingOrderNo,
    smsLogsExpanded,
    smsLogsLoading,
    smsLogsList,
    smsLogsTotal,
    smsLogsPage,
    smsLogsPhone,
    smsLogsStatus,
    showPaymentModal,
    payOrderStatus,
    payStatusRefreshing,
    paymentResult,
    captchaTypeOptions,
    providerOptions,
    smsTemplateOptions,
    alipaySignOptions,
    alipayGatewayOptions,
    smsStatusText,
    emailStatusText,
    load,
    saveAll,
    resetAll,
    loadStorageConfig,
    testStorageConnection,
    saveStorageConfig,
    saveSite,
    saveSession,
    saveSecurity,
    saveLogin,
    saveRegister,
    saveSms,
    saveFile,
    saveRateLimit,
    saveThirdParty,
    savePayment,
    saveAi,
    loadRecentSmsLogs,
    loadSmsLogs,
    openSmsLogs,
    loadRecentEmailLogs,
    openEmailLogs,
    sendTestSms,
    sendTestEmailAction,
    sendTestPayment,
    loadRecentPayOrders,
    syncPayOrderAction,
    refundPayOrderAction,
    pollPayOrderStatus,
    closePaymentModal,
  }
}
