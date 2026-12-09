import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useSiteStore } from '@/shared/site/site.store'
import { getConfig } from '@/shared/site/api'
import { getSecurityConfig, resetSecurityConfig } from '@/shared/security/security-config'

vi.mock('@/shared/site/api', () => ({
  getConfig: vi.fn(),
}))

describe('useSiteStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.clearAllMocks()
    resetSecurityConfig()
  })

  it('retries config loading after an initial failure and caches once succeeded', async () => {
    vi.mocked(getConfig)
      .mockRejectedValueOnce(new Error('Network Error'))
      .mockResolvedValueOnce({
        code: 200,
        data: {
          site: { platformName: 'Wu-Admin-Pro' },
          security: {
            sm2EncryptEnabled: true,
            sm2PublicKey: '04abcd',
          },
        },
      } as never)

    const store = useSiteStore()
    await store.ensureConfigLoaded()
    expect(store.configLoaded).toBe(false)
    expect(store.publicConfig).toBeNull()

    await store.ensureConfigLoaded()
    expect(store.configLoaded).toBe(true)
    expect(store.siteConfig.platformName).toBe('Wu-Admin-Pro')
    expect(getSecurityConfig().sm2PublicKey).toBe('04abcd')

    // 成功后再次调用直接复用缓存，不再重复发请求
    await store.ensureConfigLoaded()
    expect(getConfig).toHaveBeenCalledTimes(2)
  })
})
