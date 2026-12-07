import { defineStore } from 'pinia'
import { ref } from 'vue'
import { getConfig } from '@/shared/site/api'
import { setSecurityConfig } from '@/shared/security/security-config'

let configPromise: Promise<void> | null = null

export const useSiteStore = defineStore('site', () => {
  const disableDevtool = ref(false)
  const aiAssistantEnabled = ref(true)
  const configLoaded = ref(false)

  /**
   * 国密运行时状态（由服务端配置文件决定，页面只读展示）。
   *
   * <p>这三项的真实开关在服务器环境变量 app.security.crypto.*，
   * 管理后台无法修改，只负责如实显示，避免出现「配置已开启但页面显示关闭」的误导。</p>
   */
  const dbEncryptEnabled = ref(false)
  const blindIndexEnabled = ref(false)
  const sm2KeyVersion = ref(1)
  const siteConfig = ref<{
    platformName?: string
    platformSubtitle?: string
    loginWelcome?: string
    registerTitle?: string
    copyright?: string
    icpEnabled?: boolean
    icpNumber?: string
    icpUrl?: string
  }>({
    platformName: 'Admin Platform',
    platformSubtitle: '统一运维 · 高效管控',
    loginWelcome: 'Welcome',
    registerTitle: 'Sign Up',
    copyright: '',
    icpEnabled: false,
    icpNumber: '',
    icpUrl: 'https://beian.miit.gov.cn'
  })

  async function loadConfig() {
    configPromise = (async () => {
      try {
        const res = await getConfig()
        const data = res.data
        if (data?.site) {
          siteConfig.value = {
            ...siteConfig.value,
            ...data.site
          }
        }
        disableDevtool.value = data?.security?.disableDevtool === true
        aiAssistantEnabled.value = data?.ai?.assistantEnabled !== false

        // 从公开配置获取「签名/加密是否开启」标志与 SM2 公钥
        const sm3SignEnabled = data?.security?.sm3SignEnabled === true
        const sm4EncryptEnabled = data?.security?.sm4EncryptEnabled === true
        const sm2EncryptEnabled = data?.security?.sm2EncryptEnabled !== false
        const sm2PublicKey = data?.security?.sm2PublicKey || ''

        // 先将开关状态与 SM2 公钥写入内存（SM4/SM3会话密钥字段暂空，待登录后自动下发）
        setSecurityConfig({
          sm4EncryptEnabled,
          sm3SignEnabled,
          sm2SignEnabled: sm3SignEnabled,
          sm2EncryptEnabled,
          sm2PublicKey,
        })

        // 国密运行时状态：如实反映服务端配置文件中的真实值
        dbEncryptEnabled.value = data?.security?.dbEncryptEnabled === true
        blindIndexEnabled.value = data?.security?.blindIndexEnabled === true
        sm2KeyVersion.value = Number(data?.security?.sm2KeyVersion) || 1
      } catch {
        disableDevtool.value = false
        aiAssistantEnabled.value = true
      } finally {
        configLoaded.value = true
        configPromise = null
      }
    })()
    return configPromise
  }

  function ensureConfigLoaded() {
    if (configLoaded.value) return Promise.resolve()
    return loadConfig()
  }

  function setDisableDevtool(value: boolean) {
    disableDevtool.value = value
  }

  return {
    disableDevtool,
    aiAssistantEnabled,
    configLoaded,
    siteConfig,
    dbEncryptEnabled,
    blindIndexEnabled,
    sm2KeyVersion,
    loadConfig,
    ensureConfigLoaded,
    setDisableDevtool,
  }
})
