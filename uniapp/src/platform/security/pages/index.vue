<template>
  <PermissionBlock v-if="!canAccess" />
  <view v-else class="page-padded page-list security-page">
    <ModuleDarkHero
      title="安全风控"
      subtitle="反爬拦截 · 防重放 · 风险封禁与一键解封"
      icon="shield-o"
      theme="log"
      :count="stats.todayTotal"
      count-label="今日拦截"
    />

    <scroll-view scroll-y class="page-list__scroll" @scrolltolower="onScrollLower">
      <FadeIn :show="hasFetched">
        <StatGrid :items="statItems" :columns="3" />

        <SegmentTabs v-model="activeTab" :tabs="tabs" theme="teal" class="security-tabs" />

        <SecurityEventsTab
          v-if="activeTab === 'events'"
          v-model:ipaddr="filters.ipaddr"
          :event-type="filters.eventType"
          :is-extra-active="isExtraEventTypeActive"
          :more-label="moreEventTypeLabel"
          :can-clear="canClear"
          :list="list"
          :loading="loading"
          :finished="finished"
          :empty="empty"
          @search="applyFilters"
          @select-type="setEventType"
          @pick-extra-type="pickExtraEventType"
          @clear="confirmClear"
          @open-detail="openDetail"
        />

        <SecurityRiskTab
          v-else
          v-model:keyword="riskFilters.keyword"
          :level="riskFilters.level"
          :blocked="riskFilters.blocked"
          :can-block="canBlock"
          :can-unblock="canUnblock"
          :risk-list="riskList"
          :risk-loading="riskLoading"
          :risk-finished="riskFinished"
          :risk-empty="riskEmpty"
          :ban-score="stats.riskBanScore || 120"
          @search="applyRiskFilters"
          @select-level="setRiskLevel"
          @select-blocked="setRiskBlocked"
          @open-block="openBlock"
          @open-subject-events="openSubjectEvents"
          @unblock="handleUnblock"
        />
      </FadeIn>
    </scroll-view>

    <SecurityDetailSheet
      v-model:visible="detailVisible"
      :event="activeEvent"
      :can-block="canBlock"
      :can-delete="canDelete"
      :format-event-type-name="formatEventTypeName"
      :event-type-tone="eventTypeTone"
      @block="blockFromDetail"
      @delete="deleteFromDetail"
    />

    <SecuritySubjectEventsSheet
      v-model:visible="subjectEventsVisible"
      :loading="subjectEventsLoading"
      :subject="activeSubject"
      :events="subjectEvents"
      :format-subject-title="formatSubjectTitle"
      :format-event-type-name="formatEventTypeName"
      :event-type-tone="eventTypeTone"
    />

    <SecurityBlockSheet
      v-model:visible="blockVisible"
      v-model:principal="blockForm.principal"
      v-model:reason="blockForm.reason"
      :duration-label="blockDurationLabel"
      :blocking="blocking"
      :principal-error="blockPrincipalError"
      @pick-duration="pickDuration"
      @confirm="confirmBlock"
    />

    <AppDialogHost />
  </view>
</template>

<script setup lang="ts">
import { onMounted } from 'vue'
import { onPullDownRefresh } from '@dcloudio/uni-app'
import ModuleDarkHero from '@/shared/ui/layout/ModuleDarkHero.vue'
import FadeIn from '@/shared/ui/motion/FadeIn.vue'
import SegmentTabs from '@/shared/ui/lists/SegmentTabs.vue'
import StatGrid from '@/shared/ui/lists/StatGrid.vue'
import PermissionBlock from '@/shared/ui/feedback/PermissionBlock.vue'
import AppDialogHost from '@/shared/ui/feedback/AppDialogHost.vue'
import SecurityEventsTab from '@/platform/security/pages/components/SecurityEventsTab.vue'
import SecurityRiskTab from '@/platform/security/pages/components/SecurityRiskTab.vue'
import SecurityDetailSheet from '@/platform/security/pages/components/SecurityDetailSheet.vue'
import SecuritySubjectEventsSheet from '@/platform/security/pages/components/SecuritySubjectEventsSheet.vue'
import SecurityBlockSheet from '@/platform/security/pages/components/SecurityBlockSheet.vue'
import { useSecurityPage } from '@/platform/security/pages/composables/useSecurityPage'
import {
  extraEventTypeOptions,
  blockDurationOptions,
  formatEventTypeName,
  eventTypeTone,
  formatSubjectTitle,
} from '@/platform/security/pages/utils/display'

const {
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
} = useSecurityPage({
  extraEventTypeOptions,
  blockDurationOptions,
  formatSubjectTitle,
})

onMounted(async () => {
  await initPage()
})

onPullDownRefresh(async () => {
  await refreshCurrentTab()
  uni.stopPullDownRefresh()
})
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;

.security-page {
  display: flex;
  flex-direction: column;
  height: 100vh;
  /* #ifdef H5 */
  height: calc(100vh - var(--window-top, 0px));
  /* #endif */
  box-sizing: border-box;
  overflow: hidden;
}

.page-list__scroll {
  flex: 1;
  min-height: 0;

  :deep(.uni-scroll-view-content) {
    padding-bottom: calc(160rpx + env(safe-area-inset-bottom));
  }
}

.security-tabs {
  margin-bottom: 16rpx;
}
</style>
