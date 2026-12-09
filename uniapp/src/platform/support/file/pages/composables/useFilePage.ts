import { computed, ref } from 'vue'
import { usePageList } from '@/shared/ui/lists/usePageList'
import { useModulePermission } from '@/shared/session/permission/useModulePermission'
import {
  pageFileByGroup,
  uploadSysFile,
  deleteFile,
  deleteFileBatch,
  moveFiles,
  renameFile,
  getFileGroupList,
  createFileGroup,
  updateFileGroup,
  deleteFileGroup,
  getFileText,
  type FileRecord,
  type FileGroupVO,
} from '@/shared/support/file/api'
import type { FilePageQuery } from '@/shared/support/file/types'
import { isImage, isText } from '@/shared/support/file-type'
import { previewFile, downloadFile, isUserCancelError } from '@/platform/support/file/utils/file-preview'
import {
  showConfirm,
  showActionSheet,
  type ActionSheetItem,
} from '@/shared/ui/feedback/composables/dialog'

/** 文件中心页面逻辑与状态管理（分组筛选、多选、上传、移动、重命名、分组维护） */
export function useFilePage() {
  const { allowed, hasPerm } = useModulePermission('sys:file:list')
  const canUpload = computed(() => hasPerm('sys:file:upload'))
  const canDelete = computed(() => hasPerm('sys:file:delete'))
  const canManageGroup = computed(() => canUpload.value || canDelete.value)

  const keyword = ref('')
  const total = ref(0)

  /** 分组筛选：-1 全部、null 未分组、数字为分组 ID */
  const activeGroupId = ref<number | null>(-1)
  const groups = ref<FileGroupVO[]>([])
  const ungroupedCount = ref(0)

  /** 多选模式 */
  const selectMode = ref(false)
  const selectedIds = ref<number[]>([])

  const sheetVisible = ref(false)
  const activeFile = ref<FileRecord | null>(null)

  /** 文本文件自定义预览面板：替代系统原生 uni.showModal，支持 Markdown 渲染与图片灯箱 */
  const TEXT_PREVIEW_LIMIT = 20000
  const textPreviewVisible = ref(false)
  const textPreviewFileName = ref('')
  const textPreviewContent = ref('')
  const textPreviewLoading = ref(false)
  const textPreviewTruncated = ref(false)
  const textPreviewFileSize = ref<number | undefined>(undefined)

  const { list, loading, finished, empty, refresh, loadMore } = usePageList<FileRecord>(
    async (pageNo, pageSize) => {
      const params: FilePageQuery = {
        pageNo,
        pageSize,
        originalName: keyword.value.trim() || undefined,
      }
      if (activeGroupId.value === null) {
        params.ungrouped = true
      } else if (activeGroupId.value !== -1) {
        params.groupId = activeGroupId.value
      }
      const res = await pageFileByGroup(params)
      total.value = res.data?.total || 0
      syncActiveGroupCount()
      return { list: res.data?.list || [], total: total.value }
    },
  )

  /** 用当前列表总数同步当前分组角标 */
  function syncActiveGroupCount() {
    if (activeGroupId.value === null) {
      ungroupedCount.value = total.value
      return
    }
    if (typeof activeGroupId.value === 'number' && activeGroupId.value > 0) {
      const group = groups.value.find((g) => g.id === activeGroupId.value)
      if (group) group.fileCount = total.value
    }
  }

  async function loadGroups() {
    try {
      const res = await getFileGroupList()
      groups.value = res.data?.groups || []
      ungroupedCount.value = res.data?.ungroupedCount || 0
    } catch {
      /* 分组加载失败不阻塞文件列表 */
    }
  }

  function selectGroup(groupId: number | null) {
    if (activeGroupId.value === groupId) return
    activeGroupId.value = groupId
    exitSelectMode()
    refresh()
  }

  let groupLongPressAt = 0

  /** 点击分组标签切换筛选；长按打开管理菜单后抑制这次 click */
  function onGroupTap(group: FileGroupVO) {
    if (Date.now() - groupLongPressAt < 600) return
    selectGroup(group.id)
  }

  function onGroupLongPress(group: FileGroupVO) {
    groupLongPressAt = Date.now()
    openGroupMenu(group)
  }

  /** 文件所属分组名称，未分组返回空字符串 */
  function groupNameOf(file: FileRecord): string {
    if (!file.groupId) return ''
    return groups.value.find((g) => g.id === file.groupId)?.name || ''
  }

  function isSelected(file: FileRecord): boolean {
    return file.id != null && selectedIds.value.includes(file.id)
  }

  function toggleSelect(file: FileRecord) {
    if (file.id == null) return
    const index = selectedIds.value.indexOf(file.id)
    if (index === -1) {
      selectedIds.value.push(file.id)
    } else {
      selectedIds.value.splice(index, 1)
    }
  }

  function toggleSelectMode() {
    if (selectMode.value) {
      exitSelectMode()
      return
    }
    selectMode.value = true
    selectedIds.value = []
  }

  function exitSelectMode() {
    selectMode.value = false
    selectedIds.value = []
  }

  let longPressAt = 0

  function onFileTap(file: FileRecord) {
    // 长按打开操作菜单后会继续触发 click，这里做一次抑制，避免误触预览
    if (Date.now() - longPressAt < 600) return
    if (selectMode.value) {
      toggleSelect(file)
      return
    }
    // 文本文件走项目统一底部预览面板，避免系统 showModal 的突兀样式
    if (isText(file) && file.id) {
      openTextPreview(file)
      return
    }
    previewFile(file, { imageList: list.value })
  }

  /** 点击缩略图：图片直接打开灯箱预览（多选模式下亦支持快速看图） */
  function onThumbTap(file: FileRecord) {
    if (Date.now() - longPressAt < 600) return
    if (isImage(file)) {
      previewFile(file, { imageList: list.value })
      return
    }
    onFileTap(file)
  }

  /** 打开文本预览面板：先展示面板与加载态，再异步拉取正文 */
  async function openTextPreview(file: FileRecord) {
    if (!file.id) {
      previewFile(file, { imageList: list.value })
      return
    }
    textPreviewFileName.value = file.originalName || file.name || '文本预览'
    textPreviewFileSize.value = file.fileSize ?? file.size
    textPreviewContent.value = ''
    textPreviewTruncated.value = false
    textPreviewVisible.value = true
    textPreviewLoading.value = true
    try {
      const res = await getFileText(file.id)
      const raw = res.data || ''
      textPreviewTruncated.value = raw.length > TEXT_PREVIEW_LIMIT
      textPreviewContent.value = raw.slice(0, TEXT_PREVIEW_LIMIT)
    } catch {
      textPreviewVisible.value = false
      uni.showToast({ title: '预览失败', icon: 'none' })
    } finally {
      textPreviewLoading.value = false
    }
  }

  function onFileLongPress(file: FileRecord) {
    if (selectMode.value) return
    longPressAt = Date.now()
    openSheet(file)
  }

  function openSheet(file: FileRecord) {
    activeFile.value = file
    sheetVisible.value = true
  }

  function onDownload() {
    if (activeFile.value) downloadFile(activeFile.value)
  }

  function onDelete() {
    if (activeFile.value) confirmDelete(activeFile.value)
  }

  /** 单文件重命名：与 PC 一致，提交完整文件名 */
  async function onRename() {
    const file = activeFile.value
    if (!file?.id) return
    const { confirmed, content } = await showConfirm({
      title: '重命名',
      content: '',
      editable: true,
      inputValue: file.originalName || file.name || '',
      placeholderText: '请输入新文件名',
      confirmText: '保存',
    })
    if (!confirmed) return
    const newName = (content || '').trim()
    if (!newName) {
      uni.showToast({ title: '请输入文件名', icon: 'none' })
      return
    }
    await renameFile(file.id, newName)
    uni.showToast({ title: '重命名成功', icon: 'success' })
    await refresh()
  }

  function onMoveFile() {
    const file = activeFile.value
    if (!file?.id) return
    pickGroupAndMove([file.id])
  }

  function openBatchMove() {
    if (!selectedIds.value.length) return
    pickGroupAndMove([...selectedIds.value])
  }

  /** 选择目标分组并批量移动；未分组传 null */
  async function pickGroupAndMove(fileIds: number[]) {
    const items: ActionSheetItem[] = [
      { label: '未分组' },
      ...groups.value.map((g) => ({ label: g.name })),
    ]
    let index: number
    try {
      index = await showActionSheet({
        title: '移动到分组',
        items,
        scrollable: items.length > 8,
      })
    } catch {
      return
    }
    const targetGroupId = index === 0 ? null : (groups.value[index - 1]?.id ?? null)
    await moveFiles(fileIds, targetGroupId)
    uni.showToast({ title: '移动成功', icon: 'success' })
    exitSelectMode()
    await Promise.all([refresh(), loadGroups()])
  }

  async function confirmDelete(file: FileRecord) {
    const { confirmed } = await showConfirm({
      title: '删除文件',
      content: `确定删除「${file.originalName || file.name}」？`,
      confirmText: '删除',
      tone: 'danger',
    })
    if (!confirmed || !file.id) return
    await deleteFile(file.id)
    uni.showToast({ title: '已删除', icon: 'success' })
    await Promise.all([refresh(), loadGroups()])
  }

  async function handleBatchDelete() {
    if (!selectedIds.value.length) return
    const { confirmed } = await showConfirm({
      title: '批量删除',
      content: `确定删除选中的 ${selectedIds.value.length} 个文件吗？`,
      confirmText: '删除',
      tone: 'danger',
    })
    if (!confirmed) return
    await deleteFileBatch(selectedIds.value)
    uni.showToast({ title: '已删除', icon: 'success' })
    exitSelectMode()
    await Promise.all([refresh(), loadGroups()])
  }

  /** 新增分组 */
  async function openCreateGroup() {
    const { confirmed, content } = await showConfirm({
      title: '新增分组',
      content: '',
      editable: true,
      placeholderText: '请输入分组名称',
      confirmText: '创建',
    })
    if (!confirmed) return
    const name = (content || '').trim()
    if (!name) {
      uni.showToast({ title: '请输入分组名称', icon: 'none' })
      return
    }
    await createFileGroup({ name })
    uni.showToast({ title: '创建成功', icon: 'success' })
    await loadGroups()
  }

  /** 编辑分组 */
  async function openEditGroup(group: FileGroupVO) {
    const { confirmed, content } = await showConfirm({
      title: '编辑分组',
      content: '',
      editable: true,
      inputValue: group.name,
      placeholderText: '请输入分组名称',
      confirmText: '保存',
    })
    if (!confirmed) return
    const name = (content || '').trim()
    if (!name) {
      uni.showToast({ title: '请输入分组名称', icon: 'none' })
      return
    }
    await updateFileGroup({ id: group.id, name })
    uni.showToast({ title: '更新成功', icon: 'success' })
    await loadGroups()
  }

  /** 删除分组，组内文件回到未分组 */
  async function removeGroup(group: FileGroupVO) {
    const { confirmed } = await showConfirm({
      title: '删除分组',
      content: `确定删除分组「${group.name}」吗？分组内的文件将移动到「未分组」。`,
      confirmText: '删除',
      tone: 'danger',
    })
    if (!confirmed) return
    await deleteFileGroup(group.id)
    uni.showToast({ title: '删除成功', icon: 'success' })
    if (activeGroupId.value === group.id) {
      activeGroupId.value = -1
    }
    await Promise.all([loadGroups(), refresh()])
  }

  /** 长按或点击分组更多按钮：编辑/删除 */
  async function openGroupMenu(group: FileGroupVO) {
    const items: ActionSheetItem[] = []
    if (canUpload.value) items.push({ label: '编辑分组' })
    if (canDelete.value) items.push({ label: '删除分组', danger: true })
    if (!items.length) return
    let index: number
    try {
      index = await showActionSheet({ title: group.name, items })
    } catch {
      return
    }
    const action = items[index]?.label
    if (action === '编辑分组') await openEditGroup(group)
    if (action === '删除分组') await removeGroup(group)
  }

  async function pickLocalFile(): Promise<string> {
    return new Promise((resolve, reject) => {
      uni.chooseFile({
        count: 1,
        extension: ['.jpg', '.jpeg', '.png', '.gif', '.pdf', '.doc', '.docx', '.xls', '.xlsx', '.txt', '.zip', '.mp4'],
        success: (res) => {
          const path = res.tempFilePaths?.[0] || (res.tempFiles as { path?: string }[])?.[0]?.path
          if (path) resolve(path)
          else reject(new Error('no file'))
        },
        fail: (err) => reject(err),
      })
    })
  }

  /** 上传到当前选中的分组；全部/未分组时由后端落到未分组 */
  async function onUpload() {
    try {
      const filePath = await pickLocalFile()
      const groupId =
        typeof activeGroupId.value === 'number' && activeGroupId.value > 0
          ? activeGroupId.value
          : undefined
      uni.showLoading({ title: '上传中' })
      await uploadSysFile(filePath, groupId)
      uni.showToast({ title: '上传成功', icon: 'success' })
      await Promise.all([refresh(), loadGroups()])
    } catch (err) {
      if (isUserCancelError(err)) return
      uni.showToast({ title: '上传失败', icon: 'none' })
    } finally {
      uni.hideLoading()
    }
  }

  function onSearch() {
    exitSelectMode()
    refresh()
  }

  function getStorageLabel(type?: string): string {
    switch (type?.toLowerCase()) {
      case 'minio':
        return 'MinIO'
      case 'cos':
        return 'COS'
      case 'oss':
        return 'OSS'
      default:
        return '本地'
    }
  }

  /** 初始化页面数据 */
  async function initPage() {
    await loadGroups()
    await refresh()
  }

  /** 下拉刷新分组统计与文件列表 */
  async function refreshPage() {
    await Promise.all([loadGroups(), refresh()])
  }

  return {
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
  }
}
