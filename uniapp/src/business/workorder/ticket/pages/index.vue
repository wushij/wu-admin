<template>
  <PermissionBlock v-if="!allowed" />
  <view v-else class="page-padded page-list">
    <ModuleDarkHero
      title="工单管理"
      subtitle="跟踪处理进度"
      icon="records-o"
      theme="ticket"
      :count="total || list.length"
      count-label="工单"
    />
    <SegmentTabs v-model="statusMode" :tabs="statusTabs" scroll compact />
    <SearchBar v-model="keyword" placeholder="搜索工单标题" @search="onSearch" />

    <ListLoading v-if="loading && !list.length" />

    <scroll-view
      v-else
      scroll-y
      class="page-list__scroll page-list__scroll--filter"
      @scrolltolower="loadMore"
    >
      <ListCard v-for="item in list" :key="item.id" @click="goDetail(item.id)">
        <view class="list-card__top">
          <view class="list-card__title-row">
            <text class="list-card__title">{{ item.title }}</text>
            <view v-if="needsMyHandle(item)" class="list-card__dot" />
          </view>
          <DictTag :dict-type="DICT_TYPE.TICKET_STATUS" :value="item.status" />
        </view>
        <text class="list-card__sub">
          {{ item.assigneeName || '未分配' }} · {{ item.creatorName || '—' }}
          <text v-if="item.priority"> · {{ priorityLabel(item.priority) }}</text>
        </text>
        <text class="list-card__sub" :class="{ 'list-card__sub--danger': isOverdue(item) }">
          {{ formatListTime(item.createTime) }}
          <text v-if="item.deadline"> · 截止 {{ formatDateTime(item.deadline, true) }}</text>
        </text>
      </ListCard>
      <EmptyState v-if="empty" title="暂无工单" icon="notes-o" />
      <ListFooter v-else :loading="loading" :finished="finished" :empty="empty" />
    </scroll-view>

    <FabButton v-if="canCreate" @click="goCreate" />
  </view>
</template>

<script setup lang="ts">
import { ROUTES } from '@/shared/contracts/routes'
import { ref, computed, onMounted, watch } from 'vue'
import { onPullDownRefresh, onShow } from '@dcloudio/uni-app'
import ModuleDarkHero from '@/shared/ui/layout/ModuleDarkHero.vue'
import SearchBar from '@/shared/ui/forms/SearchBar.vue'
import ListFooter from '@/shared/ui/lists/ListFooter.vue'
import ListLoading from '@/shared/ui/lists/ListLoading.vue'
import EmptyState from '@/shared/ui/primitives/EmptyState.vue'
import { DictTag } from '@/platform/iam'
import FabButton from '@/shared/ui/layout/FabButton.vue'
import SegmentTabs from '@/shared/ui/lists/SegmentTabs.vue'
import ListCard from '@/shared/ui/lists/ListCard.vue'
import PermissionBlock from '@/shared/ui/feedback/PermissionBlock.vue'
import { usePageList } from '@/shared/ui/lists/usePageList'
import { useListPageShowRefresh } from '@/shared/ui/lists/useListPageShowRefresh'
import { useModulePermission } from '@/shared/session/permission/useModulePermission'
import { useUserStore } from '@/shared/session/user.store'
import { getDashboardStats } from '@/platform/config'
import { getTicketPage } from '@/shared/workorder/ticket/api'
import { isTicketPendingForUser } from '@/business/workorder/ticket/utils/ticket-display'
import { getDictLabel, preloadDicts } from '@/platform/iam'
import { formatListTime, formatDateTime } from '@/shared/utils/format'
import { DICT_TYPE } from '@/platform/iam'
import type { TicketVO } from '@/shared/workorder/ticket/types'

const { allowed, hasPerm } = useModulePermission('system:ticket:list')
const userStore = useUserStore()
const canCreate = computed(() => hasPerm('system:ticket:create'))
const keyword = ref('')
const total = ref(0)
const statusMode = ref('all')
const myPendingCount = ref(0)

const statusTabs = computed(() => [
  { key: 'all', label: '全部' },
  { key: 'OPEN', label: '待处理', badge: myPendingCount.value },
  { key: 'IN_PROGRESS', label: '处理中' },
  { key: 'RESOLVED', label: '已解决' },
  { key: 'CLOSED', label: '已关闭' },
])

const { list, loading, finished, empty, refresh, loadMore, refreshing } = usePageList<TicketVO>(
  async (pageNo, pageSize) => {
    const res = await getTicketPage({
      pageNo,
      pageSize,
      title: keyword.value.trim() || undefined,
      status: statusMode.value === 'all' ? undefined : statusMode.value,
    })
    total.value = res.data?.total || 0
    return { list: res.data?.list || [], total: total.value }
  },
)

function priorityLabel(priority: string) {
  return getDictLabel(DICT_TYPE.TICKET_PRIORITY, priority)
}

function isOverdue(item: TicketVO) {
  if (!item.deadline || item.status === 'CLOSED' || item.status === 'RESOLVED') return false
  return new Date(item.deadline).getTime() < Date.now()
}

function needsMyHandle(item: TicketVO) {
  return isTicketPendingForUser(item, userStore.userInfo.userId)
}

async function loadMyPendingCount() {
  try {
    const res = await getDashboardStats()
    myPendingCount.value = res.data?.ticketOpenCount ?? 0
  } catch {
    /* 非关键路径 */
  }
}

function goDetail(id: number) {
  uni.navigateTo({ url: `${ROUTES.WORKORDER.TICKET_DETAIL}?id=${id}` })
}

function goCreate() {
  uni.navigateTo({ url: ROUTES.WORKORDER.TICKET_CREATE })
}

function onSearch() {
  refresh()
}

watch(statusMode, () => refresh())

useListPageShowRefresh(refresh, { loading, refreshing })

onShow(() => {
  loadMyPendingCount()
})

onMounted(() => {
  preloadDicts([DICT_TYPE.TICKET_STATUS, DICT_TYPE.TICKET_PRIORITY])
  loadMyPendingCount()
  refresh()
})

onPullDownRefresh(async () => {
  await Promise.all([refresh(), loadMyPendingCount()])
  uni.stopPullDownRefresh()
})
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;

.list-card__sub--danger {
  color: $color-danger;
}

.list-card__title-row {
  display: flex;
  align-items: center;
  gap: 12rpx;
  flex: 1;
  min-width: 0;
}

.list-card__dot {
  width: 14rpx;
  height: 14rpx;
  border-radius: 50%;
  background: #fa5151;
  flex-shrink: 0;
}
</style>
