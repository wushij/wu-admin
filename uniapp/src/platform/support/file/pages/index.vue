<template>
  <PermissionBlock v-if="!allowed" />
  <view v-else class="file-page">
    <ModuleDarkHero
      title="文件管理"
      subtitle="点击预览 · 长按更多操作"
      icon="coupon-o"
      theme="file-store"
      :count="total || list.length"
      count-label="文件"
    />

    <!-- 分组筛选：全部 / 未分组 / 自定义分组 -->
    <scroll-view scroll-x class="file-groups-scroll" :show-scrollbar="false">
      <view class="file-groups">
        <view
          class="file-group-chip"
          :class="{ 'file-group-chip--active': activeGroupId === -1 }"
          @click="selectGroup(-1)"
        >
          <text>全部</text>
        </view>
        <view
          class="file-group-chip"
          :class="{ 'file-group-chip--active': activeGroupId === null }"
          @click="selectGroup(null)"
        >
          <text>未分组</text>
          <text v-if="ungroupedCount > 0" class="file-group-chip__count">{{ ungroupedCount }}</text>
        </view>
        <view
          v-for="group in groups"
          :key="group.id"
          class="file-group-chip"
          :class="{ 'file-group-chip--active': activeGroupId === group.id }"
          @click="onGroupTap(group)"
          @longpress="onGroupLongPress(group)"
        >
          <text class="file-group-chip__name">{{ group.name }}</text>
          <text v-if="(group.fileCount ?? 0) > 0" class="file-group-chip__count">
            {{ group.fileCount }}
          </text>
          <text
            v-if="activeGroupId === group.id && canManageGroup"
            class="file-group-chip__more"
            @click.stop="openGroupMenu(group)"
          >
            ⋯
          </text>
        </view>
        <view v-if="canUpload" class="file-group-chip file-group-chip--add" @click="openCreateGroup">
          <text>＋ 分组</text>
        </view>
      </view>
    </scroll-view>

    <!-- 搜索与多选入口 -->
    <view class="file-toolbar">
      <view class="file-toolbar__search">
        <SearchBar v-model="keyword" placeholder="搜索文件名" @search="onSearch" />
      </view>
      <button
        v-if="(canDelete || canUpload) && list.length"
        class="file-toolbar__select"
        @click="toggleSelectMode"
      >
        {{ selectMode ? '完成' : '选择' }}
      </button>
    </view>

    <ListLoading v-if="loading && !list.length" />

    <scroll-view
      v-else
      scroll-y
      class="file-page__scroll"
      :class="{ 'file-page__scroll--selecting': selectMode }"
      @scrolltolower="loadMore"
    >
      <view class="file-list">
        <view
          v-for="file in list"
          :key="file.id"
          class="file-item card--elevated"
          :class="{ 'file-item--selected': selectMode && isSelected(file) }"
          @click="onFileTap(file)"
          @longpress="onFileLongPress(file)"
        >
          <view
            v-if="selectMode"
            class="file-check"
            :class="{ 'file-check--checked': isSelected(file) }"
          >
            <text v-if="isSelected(file)" class="file-check__tick">✓</text>
          </view>
          <view class="file-item__thumb" @click.stop="onThumbTap(file)">
            <FileThumb :file="file" />
          </view>
          <view class="file-item__body">
            <text class="file-item__name">{{ file.originalName || file.name || '未命名' }}</text>
            <view class="file-item__meta-row">
              <text class="file-item__meta">
                {{ formatBytes(file.fileSize || file.size) }} · {{ formatListTime(file.createTime) }}
              </text>
              <text
                class="file-item__engine"
                :class="`file-item__engine--${file.storageType || 'local'}`"
              >
                {{ getStorageLabel(file.storageType) }}
              </text>
            </view>
            <view class="file-item__extra">
              <text v-if="groupNameOf(file)" class="file-item__group">
                {{ groupNameOf(file) }}
              </text>
              <text v-if="file.bucketName && file.storageType !== 'local'" class="file-item__bucket">
                空间: {{ file.bucketName }}
              </text>
            </view>
          </view>
          <view v-if="!selectMode" class="file-item__more" @click.stop="openSheet(file)">
            <text class="file-item__more-icon">⋯</text>
          </view>
        </view>
      </view>

      <EmptyState v-if="empty" title="暂无文件" icon="coupon-o" />
      <ListFooter v-else :loading="loading" :finished="finished" :empty="empty" />
    </scroll-view>

    <FabButton v-if="canUpload && !selectMode" @click="onUpload" />

    <!-- 批量操作栏 -->
    <view v-if="selectMode" class="batch-bar">
      <text class="batch-bar__tip">已选 {{ selectedIds.length }} 项</text>
      <view class="batch-bar__actions">
        <button
          class="batch-bar__btn"
          :disabled="!selectedIds.length || !canUpload"
          @click="openBatchMove"
        >
          移动
        </button>
        <button
          class="batch-bar__btn batch-bar__btn--danger"
          :disabled="!selectedIds.length || !canDelete"
          @click="handleBatchDelete"
        >
          删除
        </button>
        <button class="batch-bar__btn batch-bar__btn--ghost" @click="exitSelectMode">取消</button>
      </view>
    </view>

    <FileActionSheet
      :visible="sheetVisible"
      :file-name="activeFile?.originalName || activeFile?.name"
      :show-download="!!activeFile?.id"
      :show-rename="canUpload && !!activeFile?.id"
      :show-move="canUpload && !!activeFile?.id"
      :show-delete="canDelete && !!activeFile?.id"
      @close="sheetVisible = false"
      @download="onDownload"
      @rename="onRename"
      @move="onMoveFile"
      @delete="onDelete"
    />

    <FileTextPreviewSheet
      :visible="textPreviewVisible"
      :file-name="textPreviewFileName"
      :file-size="textPreviewFileSize"
      :content="textPreviewContent"
      :loading="textPreviewLoading"
      :truncated="textPreviewTruncated"
      @close="textPreviewVisible = false"
    />

    <AppDialogHost />
    <AppLightbox />
  </view>
</template>

<script setup lang="ts">
import { onMounted } from 'vue'
import { onPullDownRefresh } from '@dcloudio/uni-app'
import ModuleDarkHero from '@/shared/ui/layout/ModuleDarkHero.vue'
import SearchBar from '@/shared/ui/forms/SearchBar.vue'
import ListFooter from '@/shared/ui/lists/ListFooter.vue'
import ListLoading from '@/shared/ui/lists/ListLoading.vue'
import EmptyState from '@/shared/ui/primitives/EmptyState.vue'
import FabButton from '@/shared/ui/layout/FabButton.vue'
import FileThumb from '@/shared/ui/data/FileThumb.vue'
import FileActionSheet from '@/platform/support/file/pages/components/FileActionSheet.vue'
import FileTextPreviewSheet from '@/platform/support/file/pages/components/FileTextPreviewSheet.vue'
import AppDialogHost from '@/shared/ui/feedback/AppDialogHost.vue'
import AppLightbox from '@/shared/ui/feedback/AppLightbox.vue'
import PermissionBlock from '@/shared/ui/feedback/PermissionBlock.vue'
import { formatBytes, formatListTime } from '@/shared/utils/format'
import { useFilePage } from '@/platform/support/file/pages/composables/useFilePage'

const {
  allowed,
  canUpload,
  canDelete,
  canManageGroup,
  keyword,
  total,
  activeGroupId,
  groups,
  ungroupedCount,
  selectMode,
  selectedIds,
  sheetVisible,
  activeFile,
  textPreviewVisible,
  textPreviewFileName,
  textPreviewContent,
  textPreviewLoading,
  textPreviewTruncated,
  textPreviewFileSize,
  list,
  loading,
  finished,
  empty,
  loadMore,
  selectGroup,
  onGroupTap,
  onGroupLongPress,
  groupNameOf,
  isSelected,
  toggleSelectMode,
  exitSelectMode,
  onFileTap,
  onThumbTap,
  onFileLongPress,
  openSheet,
  onDownload,
  onDelete,
  onRename,
  onMoveFile,
  openBatchMove,
  handleBatchDelete,
  openCreateGroup,
  openGroupMenu,
  onUpload,
  onSearch,
  getStorageLabel,
  initPage,
  refreshPage,
} = useFilePage()

onMounted(async () => {
  await initPage()
})

onPullDownRefresh(async () => {
  await refreshPage()
  uni.stopPullDownRefresh()
})
</script>

<style lang="scss" scoped>
@use '@/shared/styles/common.scss' as *;
@use '@/platform/support/file/pages/styles/file-page.scss' as *;

@include file-page-styles;
</style>
