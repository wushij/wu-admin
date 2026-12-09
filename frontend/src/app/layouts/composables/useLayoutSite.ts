import { ref } from 'vue'
import { useSiteStore } from '@/shared/site/site.store'

/**
 * 布局壳站点文案。
 *
 * <p>统一消费 site store 已加载的公开配置，不再单独请求 /auth/config，
 * 避免应用启动、路由守卫与布局初始化叠加成重复请求。</p>
 */
export function useLayoutSite() {
  const siteStore = useSiteStore()
  const sitePlatformName = ref('Admin Platform')
  const sitePlatformSubtitle = ref('统一运维 · 高效管控')
  const siteCopyright = ref('')
  const siteIcpEnabled = ref(false)
  const siteIcpNumber = ref('')
  const siteIcpUrl = ref('https://beian.miit.gov.cn')

  async function loadSiteConfig() {
    try {
      await siteStore.ensureConfigLoaded()
      const site = siteStore.siteConfig
      if (site.platformName) sitePlatformName.value = site.platformName
      if (site.platformSubtitle) sitePlatformSubtitle.value = site.platformSubtitle
      if (site.copyright !== undefined) siteCopyright.value = site.copyright
      if (site.icpEnabled !== undefined) siteIcpEnabled.value = site.icpEnabled
      if (site.icpNumber !== undefined) siteIcpNumber.value = site.icpNumber
      if (site.icpUrl) siteIcpUrl.value = site.icpUrl
    } catch {
      /* 使用默认值 */
    }
  }

  return {
    sitePlatformName,
    sitePlatformSubtitle,
    siteCopyright,
    siteIcpEnabled,
    siteIcpNumber,
    siteIcpUrl,
    loadSiteConfig,
  }
}
