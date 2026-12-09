import { ref, reactive, computed, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { getConfigGroup, updateConfigGroup, getStorageConfig } from '@/platform/config/settings/api'
import { getRoleList, getUserList } from '@/platform/iam'

import { getErrorMessage, isErrorToastShown } from '@/shared/http/axiosError'
import { scrubMaskedSecrets } from '@/platform/config/settings/utils/secret'
import { useUserStore } from '@/shared/session/user.store'
import { useSiteStore } from '@/shared/site/site.store'
import type { ConfigGroupCode, ConfigGroupMap } from '@/platform/config/settings/types'

export const GROUP_CODES = [
  'site', 'session', 'file', 'rateLimit', 'login', 'register', 'thirdParty', 'payment', 'sms', 'email', 'security', 'ai',
] as const satisfies readonly ConfigGroupCode[]

const DEFAULTS = {
  site: {
    platformName: 'Admin Platform',
    platformSubtitle: '统一运维 · 高效管控',
    loginWelcome: 'Welcome',
    registerTitle: 'Sign Up',
    copyright: '',
    icpEnabled: false,
    icpNumber: '',
    icpUrl: 'https://beian.miit.gov.cn'
  },
  session: { tokenExpireHours: 24, sessionSignExpireHours: 24 },
  file: {
    maxSizeMb: 50,
    allowedExtensions:
      'jpg,jpeg,png,gif,webp,bmp,svg,pdf,doc,docx,xls,xlsx,ppt,pptx,txt,md,json,xml,zip,rar,mp4,mp3,wav,avi,mov'
  },
  rateLimit: {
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
  },
  login: {
    captchaEnabled: true,
    captchaType: 'image',
    smsLoginEnabled: false,
    smsLoginSliderCaptchaEnabled: false,
    emailLoginEnabled: false,
    emailLoginSliderCaptchaEnabled: false,
    rememberMe: true,
    maxRetryCount: 5,
    maxRetryCountIp: 20,
    lockTime: 10
  },
  register: {
    enabled: true,
    captchaEnabled: true,
    captchaType: 'image',
    defaultRoleCode: 'user',
    needAudit: false,
    minPasswordLength: 6,
    auditorUserIds: [],
  },
  thirdParty: {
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
  },
  payment: {
    wechatPay: {
      enabled: false, mchId: '', appId: '', apiV3Key: '',
      privateKey: '', certSerialNo: '', publicKeyId: '', publicKey: '', notifyUrl: '',
    },
    alipay: {
      enabled: false, appId: '', privateKey: '', publicKey: '',
      signType: 'RSA2', gatewayUrl: 'https://openapi.alipay.com/gateway.do',
      notifyUrl: '', returnUrl: '',
    },
  },
  security: {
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
  },
  sms: {
    enabled: false, provider: 'aliyunAuth',
    accessKeyId: '', accessKeySecret: '', signName: '',
    tencentAppId: '',
    templateVerifyCode: '100001', templateModifyPhone: '100002',
    templateResetPassword: '100003', templateBindPhone: '100004',
    templateVerifyBindPhone: '100005',
    schemeName: '', codeExpireMinutes: 5,
  },
  email: {
    enabled: true, provider: 'qq',
    host: 'smtp.qq.com', port: 465,
    username: '', password: '',
    fromName: 'wu-admin 系统团队',
    authEnabled: true, securityType: 'SSL',
    connectionTimeoutMs: 5000, timeoutMs: 5000, writeTimeoutMs: 5000,
    encoding: 'UTF-8', debug: false,
    codeExpireMinutes: 5, codeLength: 6,
    dailyLimitPerEmail: 20, sendIntervalSeconds: 60,
  },
  ai: {
    assistantEnabled: true,
    globalKnowledge: '',
    answerScope: 'focus',
    tokensPerUserDaily: 100000,
    roleTokenQuotas: [],
  },
} satisfies ConfigGroupMap

type ConfigState = ConfigGroupMap

function cloneConfig<T>(data: T): T {
  return JSON.parse(JSON.stringify(data)) as T
}

function setConfigGroup<K extends ConfigGroupCode>(
  state: ConfigState, code: K, value: ConfigState[K]
) {
  state[code] = value
}

export function normalizePayload<K extends ConfigGroupCode>(code: K, payload: ConfigGroupMap[K]): ConfigGroupMap[K] {
  if (code === 'login') {
    const login = payload as ConfigGroupMap['login']
    let result = login.captchaEnabled ? login : { ...login, captchaType: 'image' }
    if (!result.smsLoginEnabled) {
      result = { ...result, smsLoginSliderCaptchaEnabled: false }
    }
    return result as ConfigGroupMap[K]
  }
  if (code === 'register') {
    const register = payload as ConfigGroupMap['register']
    const base = register.captchaEnabled ? register : { ...register, captchaType: 'image' }
    const ids = Array.isArray(base.auditorUserIds) ? base.auditorUserIds : []
    return {
      ...base,
      auditorUserIds: [...new Set(ids.map(Number).filter((id) => Number.isFinite(id) && id > 0))],
    } as ConfigGroupMap[K]
  }
  return payload
}

function parseJson(str: string | undefined): unknown {
  try { return JSON.parse(str || '{}') } catch { return {} }
}

function applyGroupFromServer<K extends ConfigGroupCode>(
  savedSnapshot: ConfigState, draft: ConfigState, code: K, serverJson: Partial<ConfigGroupMap[K]>
) {
  const merged = { ...DEFAULTS[code], ...serverJson }
  if (code === 'rateLimit') {
    const rl = merged as ConfigGroupMap['rateLimit']
    if (rl.smsPerIpMinute === undefined) rl.smsPerIpMinute = 5
    if (rl.smsSendIntervalSeconds === undefined) rl.smsSendIntervalSeconds = 60
    if (rl.smsPerPhoneDaily === undefined) rl.smsPerPhoneDaily = 10
    if (rl.smsPerIpDaily === undefined) rl.smsPerIpDaily = 30
  }
  if (code === 'login') {
    const login = merged as ConfigGroupMap['login']
    if (login.captchaType === 'sms') { login.smsLoginEnabled = true; login.captchaType = 'image' }
    if (login.smsLoginEnabled === undefined) login.smsLoginEnabled = false
    if (login.smsLoginSliderCaptchaEnabled === undefined) login.smsLoginSliderCaptchaEnabled = false
    if (login.maxRetryCountIp === undefined) login.maxRetryCountIp = 20
  }
  if (code === 'register') {
    const reg = merged as ConfigGroupMap['register']
    if (!Array.isArray(reg.auditorUserIds)) reg.auditorUserIds = []
  }
  if (code === 'ai') {
    const ai = merged as ConfigGroupMap['ai']
    if (ai.assistantEnabled === undefined) ai.assistantEnabled = true
    if (ai.answerScope !== 'open') ai.answerScope = 'focus'
    if (typeof ai.tokensPerUserDaily !== 'number') ai.tokensPerUserDaily = 100000
    if (!Array.isArray(ai.roleTokenQuotas)) {
      ai.roleTokenQuotas = []
    } else {
      ai.roleTokenQuotas = ai.roleTokenQuotas
        .filter((q) => q && Number(q.roleId) > 0)
        .map((q) => ({ roleId: Number(q.roleId), tokensDaily: Number(q.tokensDaily) || 0 }))
    }
  }
  if (code === 'thirdParty') {
    const tp = merged as ConfigGroupMap['thirdParty']
    tp.tavily = { ...DEFAULTS.thirdParty.tavily, ...(tp.tavily || {}) }
    const rawWs = (tp.webSearch || {}) as Partial<ConfigGroupMap['thirdParty']['webSearch']>
    tp.webSearch = {
      ...DEFAULTS.thirdParty.webSearch,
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
  }
  if (code === 'payment') {
    const pay = merged as ConfigGroupMap['payment']
    pay.wechatPay = { ...DEFAULTS.payment.wechatPay, ...(pay.wechatPay || {}) }
    pay.alipay = { ...DEFAULTS.payment.alipay, ...(pay.alipay || {}) }
  }
  if (code === 'sms') {
    const sms = merged as ConfigGroupMap['sms']
    if ((sms.provider as string) === 'aliyun') sms.provider = 'aliyunAuth'
    if (!sms.codeExpireMinutes) sms.codeExpireMinutes = 5
    if (sms.provider === 'aliyunAuth') {
      if (!sms.templateVerifyCode) sms.templateVerifyCode = '100001'
      if (!sms.templateModifyPhone) sms.templateModifyPhone = '100002'
      if (!sms.templateResetPassword) sms.templateResetPassword = '100003'
      if (!sms.templateBindPhone) sms.templateBindPhone = '100004'
      if (!sms.templateVerifyBindPhone) sms.templateVerifyBindPhone = '100005'
    }
  }
  setConfigGroup(savedSnapshot, code, cloneConfig(merged))
  setConfigGroup(draft, code, cloneConfig(merged))
}

export interface RoleOption { id: number; name: string; code: string }
export interface UserOption { id: number; label: string }

export function useConfigDraft() {
  const userStore = useUserStore()
  const siteStore = useSiteStore()

  const canEdit = computed(() => (userStore.userInfo?.permissions || []).includes('system:config:update'))
  const activeTab = ref('site')
  const loading = ref(true)
  const saving = ref(false)
  const roleOptions = ref<RoleOption[]>([])
  const userOptions = ref<UserOption[]>([])
  const platformMaxFileMb = 500

  const savedSnapshot = reactive(cloneConfig(DEFAULTS) as ConfigState)
  const draft = reactive(cloneConfig(DEFAULTS) as ConfigState)

  /**
   * 已配置的敏感字段路径（如 payment.wechatPay.apiV3Key）。
   * 后端只返回掩码，前端清空输入框并提示「已配置有效 xxx（留空保持不变）」。
   */
  const secretConfigured = reactive<Record<string, boolean>>({})

  const isDirty = ref(false)

  const forbidConcurrentLogin = computed({
    get: () => !draft.security.isConcurrent,
    set: (value: boolean) => { draft.security.isConcurrent = !value }
  })

  function checkDirty() {
    isDirty.value = GROUP_CODES.some((code) => {
      const normalizedDraft = normalizePayload(code, cloneConfig(draft[code]))
      const normalizedSaved = normalizePayload(code, cloneConfig(savedSnapshot[code]))
      return JSON.stringify(normalizedDraft) !== JSON.stringify(normalizedSaved)
    })
  }

  watch(draft, checkDirty, { deep: true })
  watch(savedSnapshot, checkDirty, { deep: true })

  async function loadGroup(code: ConfigGroupCode) {
    try {
      const res = await getConfigGroup(code, { silent403: true })
      const serverJson = res.data?.configValue ? parseJson(res.data.configValue) : {}
      // 掩码值不进入输入框：清空并记录「已配置」，占位提示由各表单读取 secretConfigured
      for (const key of Object.keys(secretConfigured)) {
        if (key === code || key.startsWith(`${code}.`) || key.startsWith(`${code}[`)) {
          delete secretConfigured[key]
        }
      }
      const cleanJson = scrubMaskedSecrets(serverJson, code, secretConfigured)
      applyGroupFromServer(savedSnapshot, draft, code, cleanJson as Partial<ConfigGroupMap[typeof code]>)
      if (code === 'file') {
        try {
          const storageRes = await getStorageConfig({ silent403: true })
          if (storageRes?.data) {
            const data = storageRes.data
            const storageOverrides = {
              type: data.type || data.activeType || 'local',
              localPath: data.localPath,
              localDomain: data.localDomain,
              minioDomain: data.minioDomain,
              minioEndpoint: data.minioEndpoint,
              minioAccessKey: data.minioAccessKey,
              minioBucket: data.minioBucket,
              cosRegion: data.cosRegion,
              cosBucket: data.cosBucket,
              cosSecretId: data.cosSecretId,
              cosDomain: data.cosDomain,
              ossEndpoint: data.ossEndpoint,
              ossBucket: data.ossBucket,
              ossAccessKeyId: data.ossAccessKeyId,
              ossDomain: data.ossDomain,
            }
            const cleanOverrides = scrubMaskedSecrets(storageOverrides, code, secretConfigured) as typeof storageOverrides
            Object.assign(savedSnapshot.file, cleanOverrides)
            Object.assign(draft.file, cleanOverrides)
          }
        } catch {
          /* 忽略存储配置单项错误 */
        }
      }
    } catch {
      applyGroupFromServer(savedSnapshot, draft, code, {})
    }
  }

  const syncFileSnapshot = () => {
    setConfigGroup(savedSnapshot, 'file', cloneConfig(draft.file))
    checkDirty()
  }

  async function loadRoles() {
    const perms = userStore.userInfo?.permissions || []
    if (!perms.includes('system:role:list') && !perms.includes('system:role:query')) {
      roleOptions.value = [{ id: 0, name: '普通用户', code: 'user' }]
      return
    }
    try {
      const res = await getRoleList({ status: 1 })
      roleOptions.value = (res.data || []).map((r) => ({ id: r.id, name: r.name, code: r.code }))
    } catch {
      roleOptions.value = [{ id: 0, name: '普通用户', code: 'user' }]
    }
  }

  async function loadUsers() {
    const perms = userStore.userInfo?.permissions || []
    if (!perms.includes('system:user:list') && !perms.includes('system:user:query')) {
      userOptions.value = []
      return
    }
    try {
      const res = await getUserList()
      userOptions.value = (res.data || [])
        .filter((u) => u.status !== 0)
        .map((u) => ({
          id: u.id,
          label: `${u.nickname || u.username}${u.deptName ? `（${u.deptName}）` : ''}`,
        }))
    } catch {
      userOptions.value = []
    }
  }

  async function loadAll() {
    loading.value = true
    let forbidden = false
    const results = await Promise.allSettled([
      ...GROUP_CODES.map((code) => loadGroup(code)),
      loadRoles(),
      loadUsers(),
    ])
    for (const r of results) {
      if (r.status === 'rejected') {
        const msg = String((r as PromiseRejectedResult).reason?.message || '')
        if (msg.includes('权限不足')) forbidden = true
      }
    }
    if (forbidden) ElMessage.warning('部分配置无查看权限，请联系管理员')
    loading.value = false
    checkDirty()
  }

  function handleReset() {
    for (const code of GROUP_CODES) {
      setConfigGroup(draft, code, cloneConfig(savedSnapshot[code]))
    }
    checkDirty()
    ElMessage.info('已恢复为上次保存的配置')
  }

  async function handleSave() {
    checkDirty()
    if (!isDirty.value) { ElMessage.info('暂无修改，无需保存'); return }
    if (!draft.site.platformName?.trim()) {
      ElMessage.warning('请填写平台名称')
      activeTab.value = 'site'
      return
    }
    saving.value = true
    const devtoolChanged = draft.security.disableDevtool !== savedSnapshot.security.disableDevtool
    try {
      for (const code of GROUP_CODES) {
        const payload = normalizePayload(code, cloneConfig(draft[code]))
        const savedNormalized = normalizePayload(code, cloneConfig(savedSnapshot[code]))
        // 只提交真正变化的配置分组，避免未修改的 file 分组被反复写库和做远程连通性测试
        if (JSON.stringify(payload) === JSON.stringify(savedNormalized)) {
          continue
        }
        await updateConfigGroup(code, JSON.stringify(payload))
        const saved = cloneConfig(payload)
        setConfigGroup(savedSnapshot, code, saved)
        setConfigGroup(draft, code, cloneConfig(saved))
      }
      checkDirty()
      siteStore.setDisableDevtool(draft.security.disableDevtool)
      // 保存后必须拿服务端最新值，绕过 store 的内存复用
      await siteStore.loadConfig(true)
      ElMessage.success(
        devtoolChanged
          ? '保存成功，配置已生效；「禁止前端调试」已变更，请刷新页面后生效'
          : '保存成功，配置已生效',
      )
    } catch (e) {
      if (!isErrorToastShown(e)) {
        ElMessage.error(getErrorMessage(e) || '保存失败')
      }
    } finally {
      saving.value = false
    }
  }

  return {
    canEdit, activeTab, loading, saving, roleOptions, userOptions, platformMaxFileMb,
    draft, savedSnapshot, isDirty, forbidConcurrentLogin, secretConfigured,
    checkDirty, syncFileSnapshot, loadAll, handleReset, handleSave,
  }
}
