import { computed, ref, watch, type Ref } from 'vue'
import { showConfirm } from '@/shared/ui/feedback/composables/dialog'
import { queryTavilyUsage, testCustomWebSearchEngine } from '../api'
import type {
  CustomWebSearchEngine,
  TavilyUsageVO,
  ThirdPartyConfig,
} from '../types'

export interface WebSearchConfigDeps {
  /** 第三方配置草稿 */
  draft: Ref<ThirdPartyConfig>
  canEdit: () => boolean
  /** 当前展开的折叠面板名列表 */
  activeCollapse: () => string[]
  /** 密钥已配置标记映射（用于判断 Tavily Key 是否已在服务端保存） */
  secretConfigured?: () => Record<string, boolean> | undefined
}

export interface EngineBrandMeta {
  preset: 'deepseek' | 'tavily' | 'custom'
  label: string
  bg: string
}

/**
 * 联网搜索配置状态管理（Tavily 实时额度看板 + 自定义引擎增删改查/连通试搜）。
 */
export function useWebSearchConfig(deps: WebSearchConfigDeps) {
  const { draft, canEdit, activeCollapse, secretConfigured } = deps

  const sheetVisible = ref(false)
  const editingEngine = ref<CustomWebSearchEngine | null>(null)
  const testingEngineId = ref('')
  const usageLoading = ref(false)
  const tavilyUsage = ref<TavilyUsageVO | null>(null)

  const sortedProviders = computed(() => {
    const list = draft.value.webSearch?.customProviders || []
    return [...list].sort((a, b) => (a.priority ?? 10) - (b.priority ?? 10))
  })

  const nextPriority = computed(() => {
    const list = draft.value.webSearch?.customProviders || []
    if (!list.length) return 10
    return Math.max(...list.map((i) => i.priority ?? 10)) + 10
  })

  const planRemaining = computed(() => {
    if (!tavilyUsage.value) return 0
    if (typeof tavilyUsage.value.remaining === 'number') return tavilyUsage.value.remaining
    const limit = tavilyUsage.value.limit ?? 0
    const used = tavilyUsage.value.usage ?? 0
    return Math.max(0, limit - used)
  })

  const planUsagePercent = computed(() => {
    if (!tavilyUsage.value) return 0
    if (typeof tavilyUsage.value.percent === 'number') {
      return Math.min(100, Math.max(0, Math.round(tavilyUsage.value.percent)))
    }
    const limit = tavilyUsage.value.limit ?? 0
    if (limit <= 0) return 0
    const pct = Math.round(((tavilyUsage.value.usage || 0) / limit) * 100)
    return Math.min(100, Math.max(0, pct))
  })

  const quotaStatusLevel = computed<'idle' | 'error' | 'warning' | 'success'>(() => {
    if (!tavilyUsage.value) return 'idle'
    if (!tavilyUsage.value.valid) return 'error'
    return planUsagePercent.value >= 90 ? 'warning' : 'success'
  })

  const quotaProgressColor = computed(() => {
    const pct = planUsagePercent.value
    if (pct >= 95) return '#ef4444'
    if (pct >= 80) return '#f59e0b'
    if (pct >= 60) return '#3b82f6'
    return '#10b981'
  })

  function resolveEngineMeta(item: CustomWebSearchEngine): EngineBrandMeta {
    const preset = (item.preset || '').toLowerCase()
    if (preset === 'deepseek') {
      return { preset: 'deepseek', label: 'DeepSeek', bg: 'rgba(77, 107, 254, 0.12)' }
    }
    if (preset === 'tavily' || preset === 'tavily_proxy') {
      return { preset: 'tavily', label: 'Tavily', bg: 'rgba(14, 165, 233, 0.12)' }
    }
    return { preset: 'custom', label: '自定义', bg: 'rgba(139, 92, 246, 0.12)' }
  }

  function ensureTavilyDraft() {
    if (!draft.value.tavily) {
      draft.value.tavily = {
        enabled: false,
        apiKey: '',
        searchDepth: 'basic',
        maxResults: 5,
        topic: 'general',
        includeAnswer: false,
      }
    }
    return draft.value.tavily
  }

  function ensureWebSearchDraft() {
    if (!draft.value.webSearch) {
      draft.value.webSearch = {
        enabled: true,
        strategy: 'custom_first',
        fallbackToDuckDuckGo: true,
        customProviders: [],
      }
    }
    if (!Array.isArray(draft.value.webSearch.customProviders)) {
      draft.value.webSearch.customProviders = []
    }
    return draft.value.webSearch
  }

  watch(
    draft,
    () => {
      ensureTavilyDraft()
      ensureWebSearchDraft()
    },
    { immediate: true },
  )

  function openCreateSheet() {
    if (!canEdit()) return
    editingEngine.value = null
    sheetVisible.value = true
  }

  function openEditSheet(engine: CustomWebSearchEngine) {
    if (!canEdit()) return
    editingEngine.value = engine
    sheetVisible.value = true
  }

  function handleSaveEngine(saved: CustomWebSearchEngine) {
    const ws = ensureWebSearchDraft()
    const list = ws.customProviders
    const idx = list.findIndex((item) => item.id === saved.id)
    if (idx >= 0) {
      list.splice(idx, 1, saved)
    } else {
      list.push(saved)
    }
    uni.showToast({
      title: '已加入草稿，保存后生效',
      icon: 'success',
    })
  }

  async function handleRemoveProvider(id: string) {
    if (!canEdit()) return
    const { confirmed } = await showConfirm({
      title: '删除确认',
      content: '确定删除该自定义联网搜索引擎吗？保存配置后将永久移除。',
      confirmText: '删除',
      tone: 'danger',
    })
    if (!confirmed) return
    const list = draft.value.webSearch?.customProviders
    if (!list) return
    const idx = list.findIndex((item) => item.id === id)
    if (idx >= 0) {
      list.splice(idx, 1)
    }
  }

  async function handleQuickTest(engine: CustomWebSearchEngine) {
    if (testingEngineId.value) return
    testingEngineId.value = engine.id
    try {
      const res = await testCustomWebSearchEngine(engine, 'Vue 3 最新版本特性')
      const data = res.data
      if (data?.success) {
        uni.showToast({
          title: `连通成功(${data.latencyMs}ms，命中${data.results?.length || 0}条)`,
          icon: 'none',
          duration: 2500,
        })
      } else {
        uni.showToast({
          title: data?.message || `「${engine.name}」未检索到有效结果`,
          icon: 'none',
          duration: 2500,
        })
      }
    } catch {
      // HTTP 异常由全局请求拦截器统一弹窗提示，避免重复 Toast
    } finally {
      testingEngineId.value = ''
    }
  }

  async function handleQueryTavilyUsage(silent = false) {
    if (usageLoading.value) return
    usageLoading.value = true
    try {
      const res = await queryTavilyUsage(draft.value.tavily?.apiKey)
      tavilyUsage.value = res.data
      if (!silent) {
        if (res.data?.valid) {
          uni.showToast({
            title: `连通正常（套餐：${res.data.currentPlan || 'Active'}）`,
            icon: 'success',
          })
        } else {
          uni.showToast({
            title: res.data?.message || '未能获取 Tavily 额度信息',
            icon: 'none',
            duration: 2500,
          })
        }
      }
    } catch {
      // HTTP 异常由全局请求拦截器统一弹窗提示，避免重复 Toast
    } finally {
      usageLoading.value = false
    }
  }

  watch(
    () => activeCollapse(),
    (list = [], prev = []) => {
      const hasKey = Boolean(
        draft.value.tavily?.apiKey?.trim() || secretConfigured?.()?.['thirdParty.tavily.apiKey'],
      )
      if (list.includes('tavily') && !prev.includes('tavily') && hasKey) {
        void handleQueryTavilyUsage(true)
      }
    },
  )

  return {
    sheetVisible,
    editingEngine,
    testingEngineId,
    usageLoading,
    tavilyUsage,
    sortedProviders,
    nextPriority,
    planRemaining,
    planUsagePercent,
    quotaStatusLevel,
    quotaProgressColor,
    resolveEngineMeta,
    openCreateSheet,
    openEditSheet,
    handleSaveEngine,
    handleRemoveProvider,
    handleQuickTest,
    handleQueryTavilyUsage,
  }
}
