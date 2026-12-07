<template>
  <!-- 5. Tavily 联网搜索（对齐 EduMind 折叠面板与额度看板样式） -->
  <el-collapse-item name="tavily">
    <template #title>
      <span class="collapse-title-with-icon">
        <AiProviderIcon provider="tavily" :size="18" />
        <span>Tavily 联网搜索</span>
      </span>
    </template>

    <div class="tavily-config-content">
      <el-form :model="draft.tavily" label-width="120px" class="config-form wide-form" autocomplete="off" @submit.prevent>
        <el-form-item label="联网检索开关">
          <div class="switch-row">
            <el-switch v-model="draft.tavily.enabled" :disabled="!canEdit" />
            <span class="item-tip">开启后，在 AI 助手中勾选「联网搜索」时将调用 Tavily 获取全网实时动态</span>
          </div>
        </el-form-item>

        <el-form-item label="API Key">
          <div class="key-input-group">
            <el-input
              v-model="draft.tavily.apiKey"
              type="password"
              autocomplete="new-password"
              :placeholder="secretPlaceholder(props.secretConfigured?.['thirdParty.tavily.apiKey'], ' Tavily API Key', '请输入 Tavily API Key（如 tvly-dev-...）')"
              :disabled="!canEdit"
            />
            <el-button
              type="primary"
              plain
              :icon="Refresh"
              :loading="usageLoading"
              :disabled="!canEdit"
              class="test-btn"
              @click="handleQueryTavilyUsage(false)"
            >
              测试连通与查额度
            </el-button>
          </div>
        </el-form-item>

        <el-form-item label="搜索深度模式">
          <el-radio-group v-model="draft.tavily.searchDepth" :disabled="!canEdit">
            <el-radio value="basic">
              <span>基础检索 (basic)</span>
              <span class="radio-hint">急速响应，单次消耗 1 点额度</span>
            </el-radio>
            <el-radio value="advanced">
              <span>深度研究 (advanced)</span>
              <span class="radio-hint">深入检索复杂资料，单次消耗 2 点额度</span>
            </el-radio>
          </el-radio-group>
        </el-form-item>

        <el-form-item label="检索主题类别">
          <el-radio-group v-model="draft.tavily.topic" :disabled="!canEdit">
            <el-radio value="general">通用网页 (general)</el-radio>
            <el-radio value="news">实时新闻 (news)</el-radio>
          </el-radio-group>
        </el-form-item>

        <el-form-item label="单次返回条数">
          <el-input-number v-model="draft.tavily.maxResults" :min="1" :max="10" :disabled="!canEdit" />
        </el-form-item>

        <el-form-item label="AI 事实综述">
          <div class="switch-row">
            <el-switch v-model="draft.tavily.includeAnswer" :disabled="!canEdit" />
            <span class="item-tip">由 Tavily 先生成一段事实总结并注入提示词，可降低大模型幻觉</span>
          </div>
        </el-form-item>
      </el-form>

      <!-- Tavily 官方账户实时额度看板（对标 EduMind Quota Dashboard） -->
      <div v-loading="usageLoading" class="quota-dashboard-card">
        <div class="dashboard-header">
          <div class="header-left">
            <span class="badge-indicator" :class="quotaStatusClass" />
            <span class="dashboard-title">Tavily 官方账户实时额度看板</span>
            <span v-if="tavilyUsage?.currentPlan" class="plan-tag">{{ tavilyUsage.currentPlan }}</span>
          </div>
          <el-button
            link
            type="primary"
            size="small"
            :icon="Refresh"
            :loading="usageLoading"
            :disabled="!canEdit"
            @click="handleQueryTavilyUsage(false)"
          >
            刷新实时用量
          </el-button>
        </div>

        <div v-if="tavilyUsage && tavilyUsage.valid" class="dashboard-body">
          <div class="stats-grid">
            <div class="stat-card">
              <div class="stat-label">当月剩余可用额度</div>
              <div class="stat-value highlight-green">
                {{ planRemaining }}
                <span class="stat-unit">次</span>
              </div>
              <div class="stat-hint">次月自动重置刷新</div>
            </div>

            <div class="stat-card">
              <div class="stat-label">当月已消耗额度</div>
              <div class="stat-value">
                {{ tavilyUsage.usage ?? 0 }}
                <span class="stat-unit">次</span>
              </div>
              <div class="stat-hint">
                <span v-if="(tavilyUsage.limit ?? 0) > 0">总额度：{{ tavilyUsage.limit }} 次/月</span>
                <span v-else>总额度：按量计费/动态配额</span>
              </div>
            </div>

            <div class="stat-card">
              <div class="stat-label">细分调用分布</div>
              <div class="sub-metrics-list">
                <div class="sub-metric-item">
                  <span class="sub-metric-label">Search</span>
                  <span class="sub-metric-val"><b>{{ tavilyUsage.searchUsage ?? 0 }}</b> 次</span>
                </div>
                <div class="sub-metric-item">
                  <span class="sub-metric-label">Extract</span>
                  <span class="sub-metric-val"><b>{{ tavilyUsage.extractUsage ?? 0 }}</b> 次</span>
                </div>
                <div class="sub-metric-item">
                  <span class="sub-metric-label">Crawl / Research</span>
                  <span class="sub-metric-val">
                    <b>{{ (tavilyUsage.crawlUsage ?? 0) + (tavilyUsage.researchUsage ?? 0) }}</b> 次
                  </span>
                </div>
              </div>
            </div>
          </div>

          <div class="progress-section">
            <div class="progress-meta">
              <span>额度消耗占比：<b>{{ planUsagePercent }}%</b></span>
              <span v-if="(tavilyUsage.paygoLimit ?? 0) > 0">
                按量补充：{{ tavilyUsage.paygoUsage ?? 0 }} / {{ tavilyUsage.paygoLimit }}
              </span>
            </div>
            <el-progress
              :percentage="planUsagePercent"
              :color="progressColors"
              :stroke-width="8"
              :show-text="false"
            />
          </div>

          <div class="dashboard-footer">
            <span class="footer-tip">状态提示：连接正常，已同步官方配额（官方用量统计约有 15~30 分钟延迟）</span>
            <a href="https://tavily.com" target="_blank" rel="noopener noreferrer" class="portal-link">
              前往 Tavily 官方后台 ↗
            </a>
          </div>
        </div>

        <div v-else class="dashboard-empty">
          <el-icon class="empty-icon"><Compass /></el-icon>
          <div class="empty-text">
            {{ tavilyUsage?.message || '输入或配置 API Key 后，点击上方「测试连通与查额度」即可查看实时用量。' }}
          </div>
          <div class="empty-actions">
            <a href="https://tavily.com" target="_blank" rel="noopener noreferrer" class="portal-link">
              还没有密钥？前往 Tavily 免费注册获取 1,000 次/月 ↗
            </a>
          </div>
        </div>
      </div>
    </div>
  </el-collapse-item>

  <!-- 6. 自定义联网搜索引擎 -->
  <el-collapse-item name="web-search">
    <template #title>
      <span class="collapse-title-with-icon">
        <el-icon class="collapse-title-icon"><Connection /></el-icon>
        <span>自定义联网搜索引擎</span>
        <span v-if="sortedProviders.length" class="collapse-count-badge">
          {{ sortedProviders.length }} 个
        </span>
      </span>
    </template>

    <div class="web-search-pane">
      <el-form :model="draft.webSearch" label-width="120px" class="config-form wide-form" autocomplete="off" @submit.prevent>
        <el-form-item label="启用联网能力">
          <div class="switch-row">
            <el-switch v-model="draft.webSearch.enabled" :disabled="!canEdit" />
            <span class="item-tip">{{ draft.webSearch.enabled ? 'AI wu 助手可开启联网检索' : '全局停用联网' }}</span>
          </div>
        </el-form-item>

        <el-form-item label="调度优先策略">
          <el-select
            v-model="draft.webSearch.strategy"
            placeholder="请选择调度策略"
            :disabled="!canEdit || !draft.webSearch.enabled"
            style="width: 240px"
          >
            <el-option label="自定义引擎优先" value="custom_first" />
            <el-option label="Tavily 官方优先" value="tavily_first" />
          </el-select>
        </el-form-item>

        <el-form-item label="免 Key 网页兜底">
          <div class="switch-row">
            <el-switch
              v-model="draft.webSearch.fallbackToDuckDuckGo"
              :disabled="!canEdit || !draft.webSearch.enabled"
            />
            <span class="item-tip">前序引擎均无果时尝试 DuckDuckGo 网页检索</span>
          </div>
        </el-form-item>
      </el-form>

      <div class="engine-toolbar">
        <span class="engine-toolbar__label">已配置的自定义引擎</span>
        <el-button
          v-if="canEdit"
          type="primary"
          size="small"
          :icon="Plus"
          @click="openCreateDialog"
        >
          新增搜索引擎
        </el-button>
      </div>

      <div v-if="sortedProviders.length" class="ws-engine-list">
        <WebSearchEngineCard
          v-for="item in sortedProviders"
          :key="item.id"
          :item="item"
          :can-edit="canEdit"
          :testing="testingEngineId === item.id"
          :meta="resolveEngineMeta(item)"
          @toggle-enabled="item.enabled = $event"
          @test="handleQuickTest(item)"
          @edit="openEditDialog(item)"
          @remove="handleRemoveProvider(item.id)"
        />
      </div>
      <div v-else class="engine-empty-bar">
        暂无自定义联网搜索引擎，可点击右侧「新增搜索引擎」快速接入 DeepSeek、Tavily 或自定义接口
      </div>
    </div>

    <CustomWebSearchDialog
      v-model="dialogVisible"
      :editing-engine="editingEngine"
      :default-priority="nextPriority"
      @save="handleSaveEngine"
    />
  </el-collapse-item>
</template>

<script setup lang="ts">
import { Compass, Connection, Plus, Refresh } from '@element-plus/icons-vue'
import AiProviderIcon from '@/shared/ui/icons/AiProviderIcon.vue'
import type { ConfigGroupMap } from '@/platform/config/settings/types'
import { secretPlaceholder } from '@/platform/config/settings/utils/secret'
import CustomWebSearchDialog from './CustomWebSearchDialog.vue'
import { useWebSearchConfig } from './useWebSearchConfig'
import WebSearchEngineCard from './WebSearchEngineCard.vue'

const draft = defineModel<ConfigGroupMap['thirdParty']>('draft', { required: true })

const props = defineProps<{
  canEdit: boolean
  activeCollapse?: string[]
  secretConfigured?: Record<string, boolean>
}>()

const {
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
} = useWebSearchConfig({
  draft,
  canEdit: () => props.canEdit,
  activeCollapse: () => props.activeCollapse,
})
</script>

<style scoped lang="scss" src="../../styles/web-search-config.scss"></style>
