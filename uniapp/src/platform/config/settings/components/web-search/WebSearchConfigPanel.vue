<template>
  <!-- eslint-disable vue/no-mutating-props TODO(debt-props): 与面板目录一致，后续专项统一改造为 defineModel -->
  <view class="web-search-panels">
    <!-- Tavily 联网搜索 -->
    <CollapsePanel v-model="activeCollapse" name="tavily" title="Tavily 联网搜索">
      <template #icon>
        <ProviderBrandIcon provider="tavily" :size="36" />
      </template>
      <view class="form-panel form-panel--flat ws-form">
        <FormCell
          label="联网检索"
          hint="AI 助手联网时调用 Tavily"
          switch-cell
        >
          <switch
            :checked="tavilyConfig.enabled"
            :disabled="!canEdit"
            @change="onTavilySwitch('enabled', $event)"
          />
        </FormCell>
        <FormCell
          v-model="tavilyConfig.apiKey"
          label="API Key"
          editable
          boxed
          password
          hide-toggle
          :placeholder="secretPlaceholder(secretConfigured?.['thirdParty.tavily.apiKey'], ' Tavily API Key', '请输入 Tavily API Key（如 tvly-dev-...）')"
          :disabled="!canEdit"
        />
        <view class="ws-action-row">
          <button
            class="outline-btn ws-test-btn"
            :disabled="!canEdit || usageLoading"
            @tap="handleQueryTavilyUsage(false)"
          >
            {{ usageLoading ? '查询中...' : '测试连通与查额度' }}
          </button>
        </view>
        <FormCell label="搜索深度模式">
          <ConfigRadioGroup
            v-model="tavilyConfig.searchDepth"
            :options="SEARCH_DEPTH_OPTIONS"
            :disabled="!canEdit"
          />
        </FormCell>
        <FormCell label="检索主题类别">
          <ConfigRadioGroup
            v-model="tavilyConfig.topic"
            :options="TOPIC_OPTIONS"
            :disabled="!canEdit"
          />
        </FormCell>
        <FormCell label="单次返回条数">
          <NumberStepper v-model="tavilyConfig.maxResults" :min="1" :max="10" :disabled="!canEdit" />
        </FormCell>
        <FormCell
          label="AI 事实综述"
          hint="汇总事实注入提示词，降低幻觉"
          switch-cell
          last
        >
          <switch
            :checked="tavilyConfig.includeAnswer"
            :disabled="!canEdit"
            @change="onTavilySwitch('includeAnswer', $event)"
          />
        </FormCell>

        <!-- Tavily 官方账户实时额度看板 -->
        <TavilyQuotaCard
          :usage="tavilyUsage"
          :loading="usageLoading"
          :can-edit="canEdit"
          :plan-remaining="planRemaining"
          :plan-usage-percent="planUsagePercent"
          :quota-status-level="quotaStatusLevel"
          :progress-color="quotaProgressColor"
          @refresh="handleQueryTavilyUsage(false)"
        />
      </view>
    </CollapsePanel>

    <!-- 自定义联网搜索引擎 -->
    <CollapsePanel v-model="activeCollapse" name="web-search" :title="webSearchTitle">
      <template #icon>
        <ProviderBrandIcon provider="web-search" :size="36" />
      </template>
      <view class="form-panel form-panel--flat ws-form">
        <FormCell
          label="启用联网"
          :hint="webSearchConfig.enabled ? 'AI 助手可联网检索' : '全局停用联网'"
          switch-cell
        >
          <switch
            :checked="webSearchConfig.enabled"
            :disabled="!canEdit"
            @change="onWebSearchSwitch('enabled', $event)"
          />
        </FormCell>
        <FormCell label="调度优先策略">
          <ConfigRadioGroup
            v-model="webSearchConfig.strategy"
            :options="WEB_SEARCH_STRATEGY_OPTIONS"
            :disabled="!canEdit || !webSearchConfig.enabled"
          />
        </FormCell>
        <FormCell
          label="免 Key 兜底"
          hint="前序无果时用 DuckDuckGo"
          switch-cell
          last
        >
          <switch
            :checked="webSearchConfig.fallbackToDuckDuckGo"
            :disabled="!canEdit || !webSearchConfig.enabled"
            @change="onWebSearchSwitch('fallbackToDuckDuckGo', $event)"
          />
        </FormCell>

        <view class="engine-section">
          <view class="engine-toolbar">
            <text class="engine-toolbar__title">自定义引擎</text>
            <button v-if="canEdit" class="engine-add-btn" @tap="openCreateSheet">
              + 新增引擎
            </button>
          </view>

          <view v-if="sortedProviders.length" class="engine-list">
            <view v-for="item in sortedProviders" :key="item.id" class="engine-card">
              <view class="engine-card__top">
                <view class="engine-card__brand">
                  <SearchProviderIcon
                    :type="resolveEngineMeta(item).preset"
                    :size="56"
                    :bg="resolveEngineMeta(item).bg"
                  />
                  <view class="engine-card__meta">
                    <view class="engine-card__name-row">
                      <text class="engine-card__name">{{ item.name }}</text>
                      <StatusTag :label="`P${item.priority ?? 10}`" effect="primary" />
                      <StatusTag
                        :label="item.protocol === 'openai_search' ? 'OpenAI' : 'REST'"
                        effect="default"
                      />
                    </view>
                    <text class="engine-card__url">{{ item.endpointUrl || '未填写接口地址' }}</text>
                  </view>
                </view>
                <switch
                  :checked="item.enabled"
                  :disabled="!canEdit"
                  @change="onEngineToggle(item, $event)"
                />
              </view>

              <view class="engine-card__actions">
                <text
                  class="engine-op"
                  :class="{ 'is-disabled': testingEngineId === item.id }"
                  @tap="testingEngineId !== item.id && handleQuickTest(item)"
                >
                  {{ testingEngineId === item.id ? '测试中...' : '试搜' }}
                </text>
                <text v-if="canEdit" class="engine-op" @tap="openEditSheet(item)">编辑</text>
                <text v-if="canEdit" class="engine-op engine-op--danger" @tap="handleRemoveProvider(item.id)">
                  删除
                </text>
              </view>
            </view>
          </view>

          <view v-else class="engine-empty">
            <text>暂无自定义引擎，点击右上角「新增引擎」可快速接入 DeepSeek、Tavily 或私有网关</text>
          </view>
        </view>
      </view>
    </CollapsePanel>

    <CustomWebSearchSheet
      v-model:visible="sheetVisible"
      :editing-engine="editingEngine"
      :default-priority="nextPriority"
      @save="handleSaveEngine"
    />
  </view>
</template>

<script setup lang="ts">
import { computed, ref, toRef } from 'vue'
import CollapsePanel from '@/shared/ui/primitives/CollapsePanel.vue'
import StatusTag from '@/shared/ui/primitives/StatusTag.vue'
import ProviderBrandIcon from '@/shared/ui/icons/ProviderBrandIcon.vue'
import FormCell from '@/shared/ui/forms/FormCell.vue'
import NumberStepper from '@/shared/ui/forms/NumberStepper.vue'
import ConfigRadioGroup from '@/platform/config/settings/components/common/ConfigRadioGroup.vue'
import { secretPlaceholder } from '@/platform/config/settings/utils/secret'
import type { CustomWebSearchEngine, ThirdPartyConfig } from '@/platform/config/settings/types'
import { useWebSearchConfig } from '@/platform/config/settings/composables/useWebSearchConfig'
import SearchProviderIcon from './SearchProviderIcon.vue'
import CustomWebSearchSheet from './CustomWebSearchSheet.vue'
import TavilyQuotaCard from './TavilyQuotaCard.vue'
import { WEB_SEARCH_STRATEGY_OPTIONS } from './web-search-presets'

const props = defineProps<{
  thirdDraft: ThirdPartyConfig
  canEdit: boolean
  secretConfigured?: Record<string, boolean>
}>()

const SEARCH_DEPTH_OPTIONS = [
  { label: '基础检索 (1点)', value: 'basic' },
  { label: '深度研究 (2点)', value: 'advanced' },
]

const TOPIC_OPTIONS = [
  { label: '通用网页', value: 'general' },
  { label: '实时新闻', value: 'news' },
]

const activeCollapse = ref<string[]>([])

const tavilyConfig = computed(() => props.thirdDraft.tavily)
const webSearchConfig = computed(() => props.thirdDraft.webSearch)

const {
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
} = useWebSearchConfig({
  draft: toRef(props, 'thirdDraft'),
  canEdit: () => props.canEdit,
  activeCollapse: () => activeCollapse.value,
  secretConfigured: () => props.secretConfigured,
})

const webSearchTitle = computed(() =>
  sortedProviders.value.length
    ? `自定义联网搜索引擎 (${sortedProviders.value.length})`
    : '自定义联网搜索引擎',
)

function onTavilySwitch(key: 'enabled' | 'includeAnswer', e: { detail: { value: boolean } }) {
  tavilyConfig.value[key] = Boolean(e.detail?.value)
}

function onWebSearchSwitch(
  key: 'enabled' | 'fallbackToDuckDuckGo',
  e: { detail: { value: boolean } },
) {
  webSearchConfig.value[key] = Boolean(e.detail?.value)
}

function onEngineToggle(item: CustomWebSearchEngine, e: { detail: { value: boolean } }) {
  item.enabled = Boolean(e.detail?.value)
}
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;

.web-search-panels {
  display: flex;
  flex-direction: column;
}

.ws-form :deep(.form-cell__label-wrap) {
  flex: 1;
  min-width: 0;
}

.ws-form :deep(.form-cell--switch) {
  align-items: flex-start;
}

.ws-form :deep(.form-cell--switch .form-cell__body) {
  flex: none;
  padding-top: 6rpx;
}

.ws-form :deep(.form-cell__hint) {
  display: block;
  margin-top: 8rpx;
  font-size: $font-size-xs;
  color: $color-text-secondary;
  line-height: 1.5;
  white-space: normal;
}

.ws-action-row {
  padding: 16rpx 28rpx;
  border-bottom: 1rpx solid $color-border-light;
}

.ws-test-btn {
  width: 100%;
  height: 72rpx;
  line-height: 72rpx;
  font-size: $font-size-sm;
  margin: 0;
}

.engine-section {
  padding: 20rpx 24rpx 24rpx;
  border-top: 1rpx solid $color-border-light;
}

.engine-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 16rpx;
}

.engine-toolbar__title {
  font-size: $font-size-sm;
  font-weight: $font-weight-semibold;
  color: $color-text-primary;
}

.engine-add-btn {
  margin: 0;
  height: 58rpx;
  line-height: 58rpx;
  padding: 0 24rpx;
  font-size: $font-size-xs;
  font-weight: $font-weight-semibold;
  color: $color-text-inverse;
  border-radius: $radius-full;
  border: none;
  background: linear-gradient(135deg, $color-primary 0%, #6366f1 100%);
  box-shadow: $shadow-primary-btn;

  &::after {
    border: none;
  }
}

.engine-list {
  display: flex;
  flex-direction: column;
  gap: 14rpx;
}

.engine-card {
  padding: 18rpx 20rpx;
  border-radius: $radius-md;
  background: $color-bg-muted;
  border: 1rpx solid $color-border-light;
}

.engine-card__top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14rpx;
}

.engine-card__brand {
  display: flex;
  align-items: flex-start;
  gap: 14rpx;
  flex: 1;
  min-width: 0;
}

.engine-card__meta {
  flex: 1;
  min-width: 0;
}

.engine-card__name-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8rpx;
}

.engine-card__name {
  font-size: $font-size-sm;
  font-weight: $font-weight-semibold;
  color: $color-text-primary;
}

.engine-card__url {
  display: block;
  margin-top: 6rpx;
  font-size: 22rpx;
  color: $color-text-secondary;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.engine-card__actions {
  display: flex;
  justify-content: flex-end;
  gap: 28rpx;
  margin-top: 14rpx;
  padding-top: 12rpx;
  border-top: 1rpx solid $color-border-light;
}

.engine-op {
  font-size: $font-size-xs;
  color: $color-primary;
  font-weight: 500;
}

.engine-op--danger {
  color: $color-danger;
}

.engine-op.is-disabled {
  opacity: 0.45;
}

.engine-empty {
  padding: 24rpx 20rpx;
  border-radius: $radius-md;
  border: 1rpx dashed $color-border;
  font-size: $font-size-xs;
  color: $color-text-secondary;
  line-height: 1.55;
  text-align: center;
}
</style>
