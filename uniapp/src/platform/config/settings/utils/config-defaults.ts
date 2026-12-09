import type {
  AiAdminConfig,
  ConfigGroupCode,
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
  StorageConfigVO,
  ThirdPartyConfig,
} from '@/platform/config/settings/types'

export const GROUP_CODES: ConfigGroupCode[] = [
  'site', 'session', 'file', 'rateLimit', 'login', 'register', 'thirdParty', 'payment', 'sms', 'email', 'security', 'ai',
]

export const SITE_DEFAULTS: SiteAdminConfig = {
  platformName: 'Admin Platform',
  platformSubtitle: '统一运维 · 高效管控',
  loginWelcome: 'Welcome',
  registerTitle: 'Sign Up',
  copyright: '',
  icpEnabled: false,
  icpNumber: '',
  icpUrl: 'https://beian.miit.gov.cn',
}

export const SESSION_DEFAULTS: SessionAdminConfig = {
  tokenExpireHours: 24,
  sessionSignExpireHours: 24,
}

export const SECURITY_DEFAULTS: SecurityAdminConfig = {
  disableDevtool: false,
  isConcurrent: false,
  sm2EncryptEnabled: true,
  sm4EncryptEnabled: true,
  sm2SignEnabled: true,
  sm3SignEnabled: true,
  timestampEnabled: true,
  nonceEnabled: true,
  sm2EnvelopeEnabled: true,
  sm2KeyVersion: 1,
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
  riskPathScanThreshold: 15,
  riskIpWhitelist: '',
  riskCustomUaKeywords: '',
  riskAlertWebhook: '',
  honeypotEnabled: false,
  honeypotRiskDelta: 80,
  honeypotBlockSeconds: 86400,
  honeypotTarpitMs: 300,
}

export const LOGIN_DEFAULTS: LoginAdminConfig = {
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

export const REGISTER_DEFAULTS: RegisterAdminConfig = {
  enabled: true,
  captchaEnabled: true,
  captchaType: 'image',
  defaultRoleCode: 'user',
  needAudit: false,
  minPasswordLength: 6,
  auditorUserIds: [],
}

export const SMS_DEFAULTS: SmsAdminConfig = {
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

export const EMAIL_DEFAULTS: EmailAdminConfig = {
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

export const FILE_DEFAULTS: FileStorageConfig = {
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

export const STORAGE_FORM_DEFAULTS: StorageConfigVO & {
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

export const RATE_DEFAULTS: RateLimitConfig = {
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

export const AI_DEFAULTS: AiAdminConfig = {
  assistantEnabled: true,
  globalKnowledge: '',
  answerScope: 'focus',
  tokensPerUserDaily: 100000,
  roleTokenQuotas: [],
}

export const THIRD_DEFAULTS: ThirdPartyConfig = {
  wechat: { enabled: false, appId: '', appSecret: '' },
  alipay: { enabled: false, appId: '', privateKey: '', publicKey: '' },
  github: { enabled: false, clientId: '', clientSecret: '' },
  google: { enabled: false, clientId: '', clientSecret: '', redirectUri: '' },
  tavily: {
    enabled: false,
    apiKey: '',
    searchDepth: 'basic',
    maxResults: 5,
    topic: 'general',
    includeAnswer: true,
  },
  webSearch: {
    enabled: true,
    strategy: 'custom_first',
    fallbackToDuckDuckGo: true,
    customProviders: [],
  },
}

export const PAYMENT_DEFAULTS: PaymentConfig = {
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

export const CONFIG_DEFAULTS_MAP: Record<ConfigGroupCode, unknown> = {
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

export function cloneConfig<T>(data: T): T {
  return JSON.parse(JSON.stringify(data)) as T
}

export function parseJsonObject(raw?: string): Record<string, unknown> {
  try {
    const parsed = JSON.parse(raw || '{}')
    return parsed && typeof parsed === 'object' ? (parsed as Record<string, unknown>) : {}
  } catch {
    return {}
  }
}

export function normalizeLogin(payload: LoginAdminConfig): LoginAdminConfig {
  let result = payload.captchaEnabled ? payload : { ...payload, captchaType: 'image' }
  if (!result.smsLoginEnabled) result = { ...result, smsLoginSliderCaptchaEnabled: false }
  if (result.maxRetryCountIp === undefined) result = { ...result, maxRetryCountIp: 20 }
  return result
}

export function normalizeRegister(payload: RegisterAdminConfig): RegisterAdminConfig {
  const base = payload.captchaEnabled ? payload : { ...payload, captchaType: 'image' }
  const ids = Array.isArray(base.auditorUserIds) ? base.auditorUserIds : []
  return {
    ...base,
    auditorUserIds: [...new Set(ids.map(Number).filter((id) => Number.isFinite(id) && id > 0))],
  }
}

export function normalizeSms(payload: SmsAdminConfig): SmsAdminConfig {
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

export function normalizeGroup<K extends ConfigGroupCode>(code: K, payload: unknown): unknown {
  if (code === 'login') return normalizeLogin(payload as LoginAdminConfig)
  if (code === 'register') return normalizeRegister(payload as RegisterAdminConfig)
  if (code === 'sms') return normalizeSms(payload as SmsAdminConfig)
  return payload
}

export function mergeLoadedConfig<K extends ConfigGroupCode>(
  code: K,
  serverJson: Record<string, unknown>,
  defaults: unknown,
) {
  let merged = { ...(defaults as object), ...serverJson } as unknown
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
  if (code === 'thirdParty') {
    const tp = merged as ThirdPartyConfig
    tp.wechat = { ...THIRD_DEFAULTS.wechat, ...(tp.wechat || {}) }
    tp.alipay = { ...THIRD_DEFAULTS.alipay, ...(tp.alipay || {}) }
    tp.github = { ...THIRD_DEFAULTS.github, ...(tp.github || {}) }
    tp.google = { ...THIRD_DEFAULTS.google, ...(tp.google || {}) }
    tp.tavily = { ...THIRD_DEFAULTS.tavily, ...(tp.tavily || {}) }
    const rawWs = (tp.webSearch || {}) as Partial<ThirdPartyConfig['webSearch']>
    tp.webSearch = {
      ...THIRD_DEFAULTS.webSearch,
      ...rawWs,
      customProviders: Array.isArray(rawWs.customProviders)
        ? rawWs.customProviders.map((item, idx) => ({
            ...item,
            id: item?.id || `ws-${idx + 1}`,
            protocol: item?.protocol === 'openai_search' ? 'openai_search' : 'http_json',
            enabled: item?.enabled !== false,
            priority: typeof item?.priority === 'number' ? item.priority : (idx + 1) * 10,
            timeoutMs: typeof item?.timeoutMs === 'number' ? item.timeoutMs : 15000,
          }))
        : [],
    }
    merged = tp
  }
  if (code === 'payment') {
    const pay = merged as PaymentConfig
    pay.wechatPay = { ...PAYMENT_DEFAULTS.wechatPay, ...(pay.wechatPay || {}) }
    pay.alipay = { ...PAYMENT_DEFAULTS.alipay, ...(pay.alipay || {}) }
    merged = pay
  }
  return merged
}
