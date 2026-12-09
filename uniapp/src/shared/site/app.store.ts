import { defineStore } from 'pinia'
import { ref } from 'vue'
import { getConfig } from '@/shared/site/api'
import type { AuthPublicConfig } from '@/shared/site/types'
import { setSecurityConfig } from '@/shared/security/security-config'

/** 进行中的公开配置请求：应用启动与登录页并发触发时复用同一个请求 */
let configPromise: Promise<void> | null = null

export const useAppStore = defineStore('app', () => {
  const platformName = ref('Wu-Admin')
  const platformSubtitle = ref('')
  const loginWelcome = ref('欢迎登录')
  const registerTitle = ref('注册账号')
  const copyright = ref('')
  const icpEnabled = ref(false)
  const icpNumber = ref('')
  const icpUrl = ref('https://beian.miit.gov.cn')
  const aiAssistantEnabled = ref(true)
  const dbEncryptEnabled = ref(false)
  const blindIndexEnabled = ref(false)
  const sm2KeyVersion = ref(1)
  const configLoaded = ref(false)

  /**
   * 服务端下发的完整公开配置。
   * <p>登录、注册、找回密码与个人中心统一从这里读取，避免各自重复请求 {@code /auth/config}。</p>
   */
  const publicConfig = ref<AuthPublicConfig | null>(null)

  /**
   * 加载公开配置。
   *
   * <p>并发去重：应用启动与登录页可能同时触发，复用同一个进行中的请求；
   * 已加载且未强制刷新时直接复用内存数据。</p>
   */
  async function loadPublicConfig(force = false): Promise<void> {
    if (configPromise) return configPromise
    if (configLoaded.value && !force) return
    configPromise = (async () => {
      try {
        const res = await getConfig()
        publicConfig.value = res.data || null
        const site = res.data?.site
        if (site?.platformName) platformName.value = site.platformName
        if (site?.platformSubtitle) platformSubtitle.value = site.platformSubtitle
        if (site?.loginWelcome) loginWelcome.value = site.loginWelcome
        if (site?.registerTitle) registerTitle.value = site.registerTitle
        if (site?.copyright !== undefined) copyright.value = site.copyright
        if (site?.icpEnabled !== undefined) icpEnabled.value = site.icpEnabled
        if (site?.icpNumber !== undefined) icpNumber.value = site.icpNumber
        if (site?.icpUrl !== undefined) icpUrl.value = site.icpUrl
        aiAssistantEnabled.value = res.data?.ai?.assistantEnabled !== false
        dbEncryptEnabled.value = res.data?.security?.dbEncryptEnabled === true
        blindIndexEnabled.value = res.data?.security?.blindIndexEnabled === true
        sm2KeyVersion.value = Number(res.data?.security?.sm2KeyVersion) || 1

        // 从公开配置获取「签名/加密是否开启」标志，以及登录/注册使用的 SM2 公钥
        const sm3SignEnabled = res.data?.security?.sm3SignEnabled === true
        const sm4EncryptEnabled = res.data?.security?.sm4EncryptEnabled === true
        const sm2EncryptEnabled = res.data?.security?.sm2EncryptEnabled !== false
        const sm2PublicKey = res.data?.security?.sm2PublicKey || ''

        // 先将开关状态写入内存闭包（SM4/SM3密钥字段暂空，待登录后由 userStore 自动下发）
        setSecurityConfig({
          sm4EncryptEnabled,
          sm3SignEnabled,
          sm2SignEnabled: sm3SignEnabled,
          sm2EncryptEnabled,
          sm2PublicKey,
        })

        configLoaded.value = true
      } finally {
        configPromise = null
      }
    })()
    return configPromise
  }

  /** 已加载过则直接复用，未加载时才真正请求 */
  function ensurePublicConfigLoaded(): Promise<void> {
    if (configLoaded.value) return Promise.resolve()
    return loadPublicConfig()
  }

  return {
    platformName,
    platformSubtitle,
    loginWelcome,
    registerTitle,
    copyright,
    icpEnabled,
    icpNumber,
    icpUrl,
    aiAssistantEnabled,
    dbEncryptEnabled,
    blindIndexEnabled,
    sm2KeyVersion,
    configLoaded,
    publicConfig,
    loadPublicConfig,
    ensurePublicConfigLoaded,
  }
})
