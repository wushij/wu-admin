import { ref, computed, watch, type Ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { queryTavilyUsage, testCustomWebSearchEngine } from '../../api'
import type { ConfigGroupMap, CustomWebSearchEngine, TavilyUsageVO } from '../../types'
import { getErrorMessage } from '@/shared/http/axiosError'

export interface WebSearchConfigDeps {
  /** 配置草稿（由父组件 defineModel 传入） */
  draft: Ref<ConfigGroupMap['thirdParty']>
  canEdit: () => boolean
  activeCollapse: () => string[] | undefined
}

/**
 * 联网搜索配置（Tavily 额度看板 + 自定义引擎 CRUD/试搜）。
 *
 * <p>从 WebSearchConfigSection 抽离，组件只保留模板与样式。</p>
 */
export function useWebSearchConfig(deps: WebSearchConfigDeps) {
  const { draft, canEdit, activeCollapse } = deps

  const dialogVisible = ref(false)
  const editingEngine = ref<CustomWebSearchEngine | null>(null)
  const testingEngineId = ref<string>('')
  const usageLoading = ref(false)
  const tavilyUsage = ref<TavilyUsageVO | null>(null)

  const progressColors = [
    { color: '#10b981', percentage: 60 },
    { color: '#3b82f6', percentage: 80 },
    { color: '#f59e0b', percentage: 95 },
    { color: '#ef4444', percentage: 100 },
  ]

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
    // 后端已按官方配额算好剩余次数，优先直接使用；字段缺失时本地兜底
    if (typeof tavilyUsage.value.remaining === 'number') return tavilyUsage.value.remaining
    const limit = tavilyUsage.value.limit ?? 0
    const used = tavilyUsage.value.usage ?? 0
    return Math.max(0, limit - used)
  })

  const planUsagePercent = computed(() => {
    if (!tavilyUsage.value) return 0
    // 后端返回的 percent 带一位小数，进度条组件需要整数
    if (typeof tavilyUsage.value.percent === 'number') {
      return Math.min(100, Math.max(0, Math.round(tavilyUsage.value.percent)))
    }
    const limit = tavilyUsage.value.limit ?? 0
    if (limit <= 0) return 0
    const pct = Math.round(((tavilyUsage.value.usage || 0) / limit) * 100)
    return Math.min(100, Math.max(0, pct))
  })

  const quotaStatusClass = computed(() => {
    if (!tavilyUsage.value) return 'indicator--idle'
    if (!tavilyUsage.value.valid) return 'indicator--error'
    return planUsagePercent.value >= 90 ? 'indicator--warning' : 'indicator--success'
  })

  function resolveEngineMeta(item: CustomWebSearchEngine): { icon: string; bg: string } {
    const preset = (item.preset || '').toLowerCase()
    if (preset === 'deepseek') {
      return { icon: 'deepseek', bg: 'rgba(77, 107, 254, 0.12)' }
    }
    if (preset === 'tavily' || preset === 'tavily_proxy') {
      return { icon: 'tavily', bg: 'rgba(14, 165, 233, 0.12)' }
    }
    return { icon: 'custom', bg: 'rgba(139, 92, 246, 0.12)' }
  }

  function openCreateDialog() {
    if (!canEdit()) return
    editingEngine.value = null
    dialogVisible.value = true
  }

  function openEditDialog(engine: CustomWebSearchEngine) {
    if (!canEdit()) return
    editingEngine.value = engine
    dialogVisible.value = true
  }

  function handleSaveEngine(saved: CustomWebSearchEngine) {
    if (!draft.value.webSearch) {
      draft.value.webSearch = {
        enabled: true,
        strategy: 'custom_first',
        fallbackToDuckDuckGo: true,
        customProviders: [],
      }
    }
    const list = draft.value.webSearch.customProviders
    const idx = list.findIndex((item) => item.id === saved.id)
    if (idx >= 0) {
      list.splice(idx, 1, saved)
    } else {
      list.push(saved)
    }
    ElMessage.success('已加入配置草稿，请点击页面底部「保存全部」使其生效')
  }

  async function handleRemoveProvider(id: string) {
    try {
      await ElMessageBox.confirm('确定删除该自定义联网搜索引擎吗？保存配置后将永久移除。', '删除确认', {
        type: 'warning',
      })
    } catch {
      return
    }
    const list = draft.value.webSearch?.customProviders
    if (!list) return
    const idx = list.findIndex((item) => item.id === id)
    if (idx >= 0) {
      list.splice(idx, 1)
    }
  }

  async function handleQuickTest(engine: CustomWebSearchEngine) {
    testingEngineId.value = engine.id
    try {
      const res = await testCustomWebSearchEngine(engine, 'Vue 3 最新版本特性')
      const data = res.data
      if (data?.success) {
        ElMessage.success(`「${engine.name}」连通成功（${data.latencyMs}ms，命中 ${data.results?.length || 0} 条）`)
      } else {
        ElMessage.warning(data?.message || `「${engine.name}」未检索到有效结果`)
      }
    } catch (e) {
      ElMessage.error(getErrorMessage(e) || `「${engine.name}」测试失败`)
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
          ElMessage.success(`Tavily 连通正常（当前套餐：${res.data.currentPlan || 'Active'}）`)
        } else {
          ElMessage.warning(res.data?.message || '未能获取 Tavily 额度信息')
        }
      }
    } catch (e) {
      if (!silent) {
        ElMessage.error(getErrorMessage(e) || '查询 Tavily 额度失败')
      }
    } finally {
      usageLoading.value = false
    }
  }

  watch(
    () => activeCollapse(),
    (list = [], prev = []) => {
      if (list.includes('tavily') && !prev.includes('tavily') && draft.value.tavily?.apiKey?.trim()) {
        void handleQueryTavilyUsage(true)
      }
    },
  )

  return {
    dialogVisible,
    editingEngine,
    testingEngineId,
    usageLoading,
    tavilyUsage,
    progressColors,
    sortedProviders,
    nextPriority,
    planRemaining,
    planUsagePercent,
    quotaStatusClass,
    resolveEngineMeta,
    openCreateDialog,
    openEditDialog,
    handleSaveEngine,
    handleRemoveProvider,
    handleQuickTest,
    handleQueryTavilyUsage,
  }
}
