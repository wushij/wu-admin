import { describe, expect, it } from 'vitest'
import {
  SECURITY_DEFAULTS,
  THIRD_DEFAULTS,
  mergeLoadedConfig,
} from '@/platform/config/settings/utils/config-defaults'
import type { SecurityAdminConfig, ThirdPartyConfig } from '@/platform/config/settings/types'

describe('platform/config/settings/utils/config-defaults', () => {
  it('安全配置缺省保留 SM2 数字信封开关默认开启', () => {
    const merged = mergeLoadedConfig('security', {}, SECURITY_DEFAULTS) as SecurityAdminConfig
    expect(merged.sm2EnvelopeEnabled).toBe(true)

    const custom = mergeLoadedConfig(
      'security',
      { sm2EnvelopeEnabled: false },
      SECURITY_DEFAULTS,
    ) as SecurityAdminConfig
    expect(custom.sm2EnvelopeEnabled).toBe(false)
  })

  it('第三方配置合并 Tavily 与自定义联网搜索引擎字段兜底', () => {
    const merged = mergeLoadedConfig(
      'thirdParty',
      {
        tavily: { enabled: true, maxResults: 8 },
        webSearch: {
          enabled: true,
          strategy: 'tavily_first',
          customProviders: [
            {
              name: 'DeepSeek 检索',
              endpointUrl: 'https://api.deepseek.com/v1/tools/search',
            },
            {
              id: 'ws-custom-2',
              name: '兼容节点',
              protocol: 'openai_search',
              enabled: false,
              priority: 30,
              timeoutMs: 20000,
            },
          ],
        },
      },
      THIRD_DEFAULTS,
    ) as ThirdPartyConfig

    expect(merged.tavily.enabled).toBe(true)
    expect(merged.tavily.maxResults).toBe(8)
    expect(merged.tavily.searchDepth).toBe('basic')
    expect(merged.webSearch.strategy).toBe('tavily_first')
    expect(merged.webSearch.customProviders).toHaveLength(2)

    expect(merged.webSearch.customProviders[0]).toMatchObject({
      id: 'ws-1',
      protocol: 'http_json',
      enabled: true,
      priority: 10,
      timeoutMs: 15000,
    })
    expect(merged.webSearch.customProviders[1]).toMatchObject({
      id: 'ws-custom-2',
      protocol: 'openai_search',
      enabled: false,
      priority: 30,
      timeoutMs: 20000,
    })
  })
})
