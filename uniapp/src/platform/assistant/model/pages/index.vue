<template>
  <PermissionBlock v-if="!allowed" />
  <view v-else class="aimodel-page">
    <ModuleDarkHero
      title="AI 模型配置"
      subtitle="大模型与向量模型接入"
      icon="setting-o"
      theme="ai"
      :count="total"
      count-label="模型"
    />

    <!-- 统一紧凑控制区：白底搜索框 + 左右均衡的状态/类型筛选条 -->
    <view class="aimodel-controls">
      <view class="aimodel-search-wrap">
        <SearchBar v-model="keyword" placeholder="搜索模型名称" @search="onSearch" />
      </view>

      <view class="aimodel-toolbar">
        <view class="status-segmented">
          <view
            v-for="tab in statusTabs"
            :key="tab.key"
            class="status-segmented__item"
            :class="{ 'is-active': statusMode === tab.key }"
            @click="statusMode = tab.key"
          >
            <text>{{ tab.label }}</text>
          </view>
        </view>

        <view
          class="type-filter-pill"
          :class="{ 'is-filtered': Boolean(modelTypeMode) }"
          @click="pickModelType"
        >
          <text class="type-filter-pill__value">{{ modelTypeLabel }}</text>
          <IconFont name="arrow" :size="24" class="type-filter-pill__arrow" />
        </view>
      </view>
    </view>

    <ListLoading v-if="loading && !list.length" />

    <scroll-view
      v-else
      scroll-y
      class="aimodel-page__scroll"
      @scrolltolower="loadMore"
    >
      <AiModelCard
        v-for="item in list"
        :key="item.id"
        :item="item"
        :test-latency="testResults[item.id]"
        @test="handleTest"
        @default="handleDefault"
        @edit="goEdit"
        @delete="handleDelete"
      />

      <EmptyState v-if="empty" title="暂无模型配置" icon="setting-o" />
      <ListFooter v-else :loading="loading" :finished="finished" :empty="empty" />
    </scroll-view>

    <FabButton v-if="canCreate" @click="goCreate" />
    <AiWuAssistant />
    <AppDialogHost />
  </view>
</template>

<script setup lang="ts">
import { ROUTES } from '@/shared/contracts/routes'
import { ref, computed, reactive, watch, onMounted } from 'vue'
import { onPullDownRefresh, onShow } from '@dcloudio/uni-app'
import ModuleDarkHero from '@/shared/ui/layout/ModuleDarkHero.vue'
import SearchBar from '@/shared/ui/forms/SearchBar.vue'
import IconFont from '@/shared/ui/icons/IconFont.vue'
import ListFooter from '@/shared/ui/lists/ListFooter.vue'
import ListLoading from '@/shared/ui/lists/ListLoading.vue'
import EmptyState from '@/shared/ui/primitives/EmptyState.vue'
import FabButton from '@/shared/ui/layout/FabButton.vue'
import PermissionBlock from '@/shared/ui/feedback/PermissionBlock.vue'
import AppDialogHost from '@/shared/ui/feedback/AppDialogHost.vue'
import { usePageList } from '@/shared/ui/lists/usePageList'
import { useModulePermission } from '@/shared/session/permission/useModulePermission'
import { pageAiModel, deleteAiModel, setDefaultAiModel, testAiModel } from '@/platform/assistant/model/api'
import type { AiModelVO } from '@/platform/assistant/model/types'
import AiModelCard from '@/platform/assistant/model/components/AiModelCard.vue'
import { showConfirm, showActionSheet } from '@/shared/ui/feedback/stores/dialog'

const { allowed, hasPerm } = useModulePermission('system:ai-model:list')
const canCreate = computed(() => hasPerm('system:ai-model:create'))

const keyword = ref('')
const total = ref(0)
const statusMode = ref('all')
const statusTabs = [
  { key: 'all', label: '全部' },
  { key: '1', label: '已启用' },
  { key: '0', label: '已停用' },
]

/** 模型类型筛选：'' 全部 / chat 对话 / embedding 向量 */
const modelTypeMode = ref('')
const modelTypeOptions: { label: string; value: string }[] = [
  { label: '全部类型', value: '' },
  { label: '对话模型', value: 'chat' },
  { label: '向量模型', value: 'embedding' },
]
const modelTypeLabel = computed(
  () => modelTypeOptions.find((item) => item.value === modelTypeMode.value)?.label || '全部类型',
)

/** id -> 延迟ms（-1 表示失败） */
const testResults = reactive<Record<number, number>>({})

const { list, loading, refreshing, finished, empty, refresh, loadMore } = usePageList<AiModelVO>(
  async (pageNo, pageSize) => {
    const res = await pageAiModel({
      pageNo,
      pageSize,
      name: keyword.value.trim() || undefined,
      modelType: modelTypeMode.value || undefined,
      status: statusMode.value === 'all' ? undefined : Number(statusMode.value),
    })
    total.value = res.data?.total || 0
    return { list: res.data?.list || [], total: total.value }
  },
)

async function handleTest(item: AiModelVO) {
  uni.showLoading({ title: '测试中…', mask: true })
  try {
    const res = await testAiModel({ id: item.id })
    testResults[item.id] = res.data ?? 0
    uni.hideLoading()
    uni.showToast({ title: `连接正常 ${res.data}ms`, icon: 'success' })
  } catch {
    testResults[item.id] = -1
    uni.hideLoading()
  }
}

async function handleDefault(item: AiModelVO) {
  await setDefaultAiModel(item.id)
  uni.showToast({ title: '已设为默认', icon: 'success' })
  await refresh({ silent: true })
}

async function handleDelete(item: AiModelVO) {
  const res = await showConfirm({
    title: '删除模型配置',
    content: `确定要删除模型配置「${item.name}」吗？此操作不可撤销！`,
    confirmText: '删除',
    cancelText: '取消',
    tone: 'danger',
  })
  if (!res.confirmed) return
  await deleteAiModel(item.id)
  uni.showToast({ title: '已删除', icon: 'success' })
  await refresh({ silent: true })
}

function goCreate() {
  uni.navigateTo({ url: ROUTES.ASSISTANT.MODEL_FORM + '?mode=create' })
}

function goEdit(id: number) {
  uni.navigateTo({ url: `${ROUTES.ASSISTANT.MODEL_FORM}?id=${id}` })
}

function onSearch() {
  refresh({ silent: true })
}

watch(statusMode, () => refresh({ silent: true }))
watch(modelTypeMode, () => refresh({ silent: true }))

async function pickModelType() {
  try {
    const index = await showActionSheet({
      title: '模型类型',
      items: modelTypeOptions.map((item) => ({ label: item.label })),
    })
    if (index < 0) return
    modelTypeMode.value = modelTypeOptions[index].value
  } catch {
    /* 用户取消，忽略 */
  }
}

const skipNextShowRefresh = ref(true)
onMounted(() => refresh())
onShow(async () => {
  if (skipNextShowRefresh.value) {
    skipNextShowRefresh.value = false
    return
  }
  if (loading.value || refreshing.value) return
  await refresh({ silent: true })
})
onPullDownRefresh(async () => {
  try {
    await refresh()
  } finally {
    uni.stopPullDownRefresh()
  }
})
</script>

<style lang="scss" scoped>


.aimodel-page {
  @include mine-page-bg;
  display: flex;
  flex-direction: column;
  height: 100vh;
  /* #ifdef H5 */
  height: calc(100vh - var(--window-top, 0px));
  /* #endif */
  box-sizing: border-box;
  overflow: hidden;
  padding: $page-padding-y $page-padding-x 0;
}

.aimodel-controls {
  display: flex;
  flex-direction: column;
  gap: 16rpx;
  margin-bottom: 18rpx;
}

.aimodel-search-wrap :deep(.search-bar) {
  margin-bottom: 0;
  height: 76rpx;
  background: $color-bg-card;
  border: 1rpx solid $color-border-light;
  border-radius: $radius-lg;
  box-shadow: $shadow-card;
}

.aimodel-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14rpx;
}

.status-segmented {
  display: flex;
  align-items: center;
  gap: 6rpx;
  padding: 6rpx;
  border-radius: $radius-full;
  background: $color-bg-card;
  border: 1rpx solid $color-border-light;
  box-shadow: $shadow-card;
}

.status-segmented__item {
  height: 52rpx;
  padding: 0 22rpx;
  border-radius: $radius-full;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: background-color $duration-fast ease, transform $duration-fast $ease-out;

  text {
    font-size: 24rpx;
    color: $color-text-secondary;
    font-weight: 500;
    white-space: nowrap;
  }

  &.is-active {
    background: linear-gradient(135deg, $color-primary 0%, #6366f1 100%);
    box-shadow: 0 4rpx 12rpx rgba(79, 70, 229, 0.25);

    text {
      color: $color-text-inverse;
      font-weight: $font-weight-semibold;
    }
  }
}

.type-filter-pill {
  display: inline-flex;
  align-items: center;
  gap: 6rpx;
  height: 64rpx;
  padding: 0 22rpx;
  border-radius: $radius-full;
  background: $color-bg-card;
  border: 1rpx solid $color-border-light;
  box-shadow: $shadow-card;
  flex-shrink: 0;

  &.is-filtered {
    border-color: rgba(79, 70, 229, 0.4);
    background: $color-primary-muted;

    .type-filter-pill__value {
      color: $color-primary;
    }
  }
}

.type-filter-pill__value {
  font-size: 24rpx;
  font-weight: $font-weight-semibold;
  color: $color-text-primary;
  white-space: nowrap;
}

.type-filter-pill__arrow {
  color: $color-text-secondary;
  transform: rotate(90deg);
}

.aimodel-page__scroll {
  flex: 1;
  min-height: 0;

  :deep(.uni-scroll-view-content) {
    padding-top: 4rpx;
    padding-bottom: calc(160rpx + env(safe-area-inset-bottom));
  }
}
</style>
