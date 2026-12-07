import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ref } from 'vue'
import { cloneConfig, THIRD_DEFAULTS } from '@/platform/config/settings/utils/config-defaults'
import type { CustomWebSearchEngine, ThirdPartyConfig } from '@/platform/config/settings/types'

const mockShowConfirm = vi.fn()
const mockQueryTavilyUsage = vi.fn()
const mockTestCustomWebSearchEngine = vi.fn()

vi.mock('@/shared/ui/feedback/composables/dialog', () => ({
  showConfirm: (...args: unknown[]) => mockShowConfirm(...args),
}))

vi.mock('@/platform/config/settings/api', () => ({
  queryTavilyUsage: (...args: unknown[]) => mockQueryTavilyUsage(...args),
  testCustomWebSearchEngine: (...args: unknown[]) => mockTestCustomWebSearchEngine(...args),
}))

import { useWebSearchConfig } from '@/platform/config/settings/composables/useWebSearchConfig'

function buildEngine(overrides: Partial<CustomWebSearchEngine> = {}): CustomWebSearchEngine {
  return {
    id: 'ws-1',
    name: 'DeepSeek 搜索',
    preset: 'deepseek',
    protocol: 'http_json',
    enabled: true,
    priority: 10,
    endpointUrl: 'https://api.deepseek.com/v1/tools/search',
    httpMethod: 'POST',
    apiKey: '',
    timeoutMs: 15000,
    ...overrides,
  }
}

describe('platform/config/settings/composables/useWebSearchConfig', () => {
  beforeEach(() => {
    vi.clearAllMocks()
    ;(globalThis as unknown as { uni: { showToast: ReturnType<typeof vi.fn> } }).uni = {
      showToast: vi.fn(),
    }
  })

  it('支持自定义引擎排序、新增/编辑以及二次确认删除', async () => {
    const draft = ref<ThirdPartyConfig>(cloneConfig(THIRD_DEFAULTS))
    draft.value.webSearch.customProviders = [
      buildEngine({ id: 'ws-b', name: '引擎B', priority: 30 }),
      buildEngine({ id: 'ws-a', name: '引擎A', priority: 10 }),
    ]

    const ws = useWebSearchConfig({
      draft,
      canEdit: () => true,
      activeCollapse: () => [],
    })

    expect(ws.sortedProviders.value.map((item) => item.id)).toEqual(['ws-a', 'ws-b'])
    expect(ws.nextPriority.value).toBe(40)

    ws.handleSaveEngine(buildEngine({ id: 'ws-c', name: '引擎C', priority: 20 }))
    expect(ws.sortedProviders.value.map((item) => item.id)).toEqual(['ws-a', 'ws-c', 'ws-b'])

    ws.handleSaveEngine(buildEngine({ id: 'ws-c', name: '引擎C-改', priority: 5 }))
    expect(ws.sortedProviders.value[0]).toMatchObject({ id: 'ws-c', name: '引擎C-改' })

    mockShowConfirm.mockResolvedValueOnce({ confirmed: false })
    await ws.handleRemoveProvider('ws-c')
    expect(draft.value.webSearch.customProviders).toHaveLength(3)

    mockShowConfirm.mockResolvedValueOnce({ confirmed: true })
    await ws.handleRemoveProvider('ws-c')
    expect(draft.value.webSearch.customProviders.map((item) => item.id)).not.toContain('ws-c')
  })

  it('查询 Tavily 实时额度并计算剩余次数和占比', async () => {
    const draft = ref<ThirdPartyConfig>(cloneConfig(THIRD_DEFAULTS))
    draft.value.tavily.apiKey = 'tvly-dev-test'

    mockQueryTavilyUsage.mockResolvedValueOnce({
      code: 200,
      data: {
        valid: true,
        currentPlan: 'Researcher',
        usage: 250,
        limit: 1000,
        searchUsage: 200,
        extractUsage: 50,
        crawlUsage: 0,
        researchUsage: 0,
      },
    })

    const ws = useWebSearchConfig({
      draft,
      canEdit: () => true,
      activeCollapse: () => [],
    })

    await ws.handleQueryTavilyUsage(true)

    expect(mockQueryTavilyUsage).toHaveBeenCalledWith('tvly-dev-test')
    expect(ws.planRemaining.value).toBe(750)
    expect(ws.planUsagePercent.value).toBe(25)
    expect(ws.quotaStatusLevel.value).toBe('success')
  })
})
