import { computed, reactive, ref, watch } from 'vue'
import { usePageList } from '@/shared/ui/lists/usePageList'
import type { StatItem } from '@/shared/ui/lists/StatGrid.vue'
import { useModulePermission } from '@/shared/session/permission/useModulePermission'
import {
  getSecurityEvents,
  getSecurityStats,
  getRiskSubjects,
  getRiskSubjectEvents,
  unblockRiskSubject,
  blockRiskSubject,
  deleteSecurityEvent,
  clearSecurityEvents,
} from '@/platform/security/api'
import type {
  SecurityEventVO,
  SecurityStatsVO,
  RiskSubjectVO,
  RiskSubjectPageQuery,
} from '@/platform/security/types'
import { showActionSheet, showConfirm } from '@/shared/ui/feedback/composables/dialog'
import { showSuccessToast } from '@/shared/ui/feedback/app-toast'
import { toastLocalError } from '@/shared/http/error'

/** 安全页面逻辑所需注入项（与展示格式化解耦，避免 composable 反向依赖 pages 下视图/工具） */
export interface UseSecurityPageDeps {
  extraEventTypeOptions: Array<{ label: string; value: string }>
  blockDurationOptions: Array<{ label: string; value: number }>
  formatSubjectTitle: (item: RiskSubjectVO) => string
}

/** 安全风控监控页状态与操作编排 */
export function useSecurityPage(deps: UseSecurityPageDeps) {
  const { allowed, hasPerm } = useModulePermission('system:security:query')
  // 菜单权限与查询权限任一命中即可进入，后端接口仍会做严格校验
  const canAccess = computed(() => allowed.value || hasPerm('system:security:list'))
  const canUnblock = computed(() => hasPerm('system:security:unblock'))
  const canBlock = computed(() => hasPerm('system:security:block'))
  const canDelete = computed(() => hasPerm('system:security:delete'))
  const canClear = computed(() => hasPerm('system:security:clear'))

  const tabs = [
    { key: 'events', label: '拦截事件' },
    { key: 'risk', label: '风险主体' },
  ]
  const activeTab = ref<'events' | 'risk'>('events')
  const hasFetched = ref(false)

  const stats = reactive<SecurityStatsVO>({
    todayTotal: 0,
    todayBlocked: 0,
    todayForbidden: 0,
    todayWarning: 0,
    todayChallenge: 0,
    todayUaBlock: 0,
    todayReplayBlock: 0,
    todayHoneypot: 0,
    todayPermissionDenied: 0,
    activeBlockedCount: 0,
    activeRiskCount: 0,
    riskLevelDistribution: {},
    topRiskSubjects: [],
  })

  const statItems = computed<StatItem[]>(() => [
    { label: '今日拦截', value: stats.todayTotal, tone: 'primary' },
    { label: '爬虫嗅探', value: stats.todayUaBlock, tone: 'warning' },
    { label: '重放攻击', value: stats.todayReplayBlock, tone: 'info' },
    { label: '蜜罐击中', value: stats.todayHoneypot, tone: 'success' },
    { label: '自动封禁', value: stats.todayForbidden, tone: 'danger' },
    { label: '当前封禁', value: stats.activeBlockedCount, tone: 'danger' },
  ])

  const filters = reactive({
    ipaddr: '',
    eventType: '',
  })

  const isExtraEventTypeActive = computed(() => {
    return deps.extraEventTypeOptions.some((item) => item.value === filters.eventType)
  })

  const moreEventTypeLabel = computed(() => {
    const match = deps.extraEventTypeOptions.find((item) => item.value === filters.eventType)
    return match ? `${match.label} ▾` : '更多 ▾'
  })

  const {
    list,
    loading,
    finished,
    empty,
    refresh,
    loadMore,
  } = usePageList<SecurityEventVO>(async (pageNo, pageSize) => {
    const res = await getSecurityEvents({
      pageNo,
      pageSize,
      ipaddr: filters.ipaddr.trim() || undefined,
      eventType: filters.eventType || undefined,
    })
    return { list: res.data?.list || [], total: res.data?.total || 0 }
  })

  const riskFilters = reactive<RiskSubjectPageQuery & { keyword: string }>({
    keyword: '',
    level: undefined,
    blocked: undefined,
  })

  const {
    list: riskList,
    loading: riskLoading,
    finished: riskFinished,
    empty: riskEmpty,
    refresh: refreshRisk,
    loadMore: loadMoreRisk,
  } = usePageList<RiskSubjectVO>(async (pageNo, pageSize) => {
    const res = await getRiskSubjects({
      pageNo,
      pageSize,
      keyword: (riskFilters.keyword || '').trim() || undefined,
      level: riskFilters.level,
      blocked: riskFilters.blocked,
    })
    return { list: res.data?.list || [], total: res.data?.total || 0 }
  })

  const subjectEventsVisible = ref(false)
  const subjectEventsLoading = ref(false)
  const subjectEvents = ref<SecurityEventVO[]>([])
  const activeSubject = ref<RiskSubjectVO | null>(null)

  const detailVisible = ref(false)
  const activeEvent = ref<SecurityEventVO | null>(null)

  const blockVisible = ref(false)
  const blocking = ref(false)
  const blockPrincipalError = ref('')
  const blockForm = reactive({
    principal: '',
    duration: 3600,
    reason: '',
  })

  watch(
    () => blockForm.principal,
    () => {
      if (blockPrincipalError.value) blockPrincipalError.value = ''
    },
  )

  const blockDurationLabel = computed(
    () => deps.blockDurationOptions.find((item) => item.value === blockForm.duration)?.label || '1 小时',
  )

  /** 加载安全统计看板 */
  async function loadStats() {
    try {
      const res = await getSecurityStats()
      if (res.data) Object.assign(stats, res.data)
    } catch {
      /* 全局错误处理已提示 */
    }
  }

  /** 刷新风险主体列表 */
  async function loadRiskList() {
    await refreshRisk({ silent: true })
  }

  /** 刷新拦截事件列表 */
  async function loadEvents() {
    await refresh()
    hasFetched.value = true
  }

  /** 弹出更多细分事件类型选择器 */
  async function pickExtraEventType() {
    try {
      const index = await showActionSheet({
        title: '选择细分事件类型',
        items: deps.extraEventTypeOptions.map((item) => ({ label: item.label })),
      })
      const selected = deps.extraEventTypeOptions[index]
      if (selected) {
        setEventType(selected.value)
      }
    } catch {
      /* 用户取消选择 */
    }
  }

  function applyRiskFilters() {
    void loadRiskList()
  }

  function setRiskLevel(value: number | undefined) {
    riskFilters.level = value
    void loadRiskList()
  }

  function setRiskBlocked(value: boolean | undefined) {
    riskFilters.blocked = value
    void loadRiskList()
  }

  /** 打开指定风险主体最近事件抽屉 */
  async function openSubjectEvents(item: RiskSubjectVO) {
    activeSubject.value = item
    subjectEvents.value = []
    subjectEventsVisible.value = true
    subjectEventsLoading.value = true
    try {
      const res = await getRiskSubjectEvents(item.principal, 50)
      subjectEvents.value = res.data || []
    } catch {
      /* 全局错误处理已提示 */
    } finally {
      subjectEventsLoading.value = false
    }
  }

  function applyFilters() {
    activeTab.value = 'events'
    void loadEvents()
  }

  function setEventType(value: string) {
    filters.eventType = value
    void loadEvents()
  }

  function onScrollLower() {
    if (activeTab.value === 'events') {
      loadMore()
    } else {
      loadMoreRisk()
    }
  }

  watch(activeTab, (tab) => {
    if (tab === 'events') {
      void loadEvents()
    } else {
      void loadRiskList()
    }
  })

  function openDetail(item: SecurityEventVO) {
    activeEvent.value = item
    detailVisible.value = true
  }

  function blockFromDetail() {
    if (!activeEvent.value) return
    const target = activeEvent.value.principal || activeEvent.value.ipaddr
    detailVisible.value = false
    openBlock(target)
  }

  async function deleteFromDetail() {
    if (!activeEvent.value?.id) return
    const id = activeEvent.value.id
    detailVisible.value = false
    await confirmDelete(id)
  }

  async function confirmDelete(id: number) {
    const { confirmed } = await showConfirm({
      title: '删除事件',
      content: '确定删除这条安全拦截事件记录吗？',
      confirmText: '删除',
      tone: 'danger',
    })
    if (!confirmed) return
    await deleteSecurityEvent(id)
    showSuccessToast('删除成功')
    await loadEvents()
    await loadStats()
  }

  async function confirmClear() {
    const { confirmed } = await showConfirm({
      title: '清空安全事件',
      content: '确定清空全部安全拦截事件审计日志吗？清空后不可恢复。',
      confirmText: '确认清空',
      tone: 'danger',
    })
    if (!confirmed) return
    await clearSecurityEvents()
    showSuccessToast('安全事件已清空')
    await loadEvents()
    await loadStats()
  }

  async function handleUnblock(item: RiskSubjectVO) {
    const title = deps.formatSubjectTitle(item)
    const { confirmed } = await showConfirm({
      title: '解除封禁',
      content: `确认解除对风险主体「${title}」的封禁并清零风险分吗？`,
      confirmText: '立即解封',
    })
    if (!confirmed) return
    await unblockRiskSubject(item.principal, true)
    showSuccessToast(`【${title}】已解封并清零风险分`)
    await Promise.all([loadRiskList(), loadEvents(), loadStats()])
  }

  function openBlock(principal = '') {
    blockPrincipalError.value = ''
    blockForm.principal = principal
    blockForm.duration = 3600
    blockForm.reason = principal ? '管理员从事件明细中手动拉黑' : '管理员手动封禁'
    blockVisible.value = true
  }

  async function pickDuration() {
    try {
      const index = await showActionSheet({
        title: '选择封禁时长',
        items: deps.blockDurationOptions.map((item) => ({ label: item.label })),
      })
      const option = deps.blockDurationOptions[index]
      if (option) blockForm.duration = option.value
    } catch {
      /* 取消选择 */
    }
  }

  async function confirmBlock() {
    const principal = blockForm.principal.trim()
    if (!principal) {
      blockPrincipalError.value = '请输入待封禁的 IP 地址、用户名或 user:ID'
      return
    }
    blockPrincipalError.value = ''
    blocking.value = true
    try {
      await blockRiskSubject(principal, blockForm.duration, blockForm.reason.trim() || '管理员手动封禁')
      showSuccessToast('已加入封禁名单')
      blockVisible.value = false
      await Promise.all([loadRiskList(), loadEvents(), loadStats()])
    } catch (err) {
      toastLocalError(err, '封禁操作失败')
    } finally {
      blocking.value = false
    }
  }

  /** 首屏初始化加载 */
  async function initPage() {
    await loadEvents()
    await Promise.all([loadStats(), loadRiskList()])
  }

  /** 下拉刷新当前激活列表及统计看板 */
  async function refreshCurrentTab() {
    if (activeTab.value === 'events') {
      await loadEvents()
    } else {
      await loadRiskList()
    }
    await loadStats()
  }

  return {
    canAccess,
    canUnblock,
    canBlock,
    canDelete,
    canClear,
    tabs,
    activeTab,
    hasFetched,
    stats,
    statItems,
    filters,
    isExtraEventTypeActive,
    moreEventTypeLabel,
    list,
    loading,
    finished,
    empty,
    riskFilters,
    riskList,
    riskLoading,
    riskFinished,
    riskEmpty,
    subjectEventsVisible,
    subjectEventsLoading,
    subjectEvents,
    activeSubject,
    detailVisible,
    activeEvent,
    blockVisible,
    blocking,
    blockPrincipalError,
    blockForm,
    blockDurationLabel,
    pickExtraEventType,
    applyRiskFilters,
    setRiskLevel,
    setRiskBlocked,
    openSubjectEvents,
    applyFilters,
    setEventType,
    onScrollLower,
    openDetail,
    blockFromDetail,
    deleteFromDetail,
    confirmClear,
    handleUnblock,
    openBlock,
    pickDuration,
    confirmBlock,
    initPage,
    refreshCurrentTab,
  }
}
