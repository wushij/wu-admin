import { ROUTES } from '@/shared/contracts/routes'
import { appendNavFromParam } from '@/shared/utils/nav-from'
import { setUserSelectMultiIds } from './user/user-select-multi-init'
import { setTreeSelectDeptIds, setTreeSelectPostIds } from './org/tree-select-init'

/** 用户选择器入参（跨模块只经 iam/index.ts 调用，禁止深导 utils） */
export interface UserPickerOptions {
  /** 多选模式 */
  multi?: boolean
  /** 负责人单选标记（与 user/select 页 query.pick 对齐） */
  pick?: string | number
  /** 已选用户 ID（单选回填） */
  initialId?: number | string
  /** 已选用户 ID（多选回填） */
  initialIds?: number[]
  allowEmpty?: boolean
  emptyLabel?: string
  title?: string
  /** uni.navigateTo 的跨页回传事件 */
  events?: Record<string, (...args: never[]) => void>
}

/** 打开用户选择页（自动写入多选回填缓存并拼接统一 query） */
export function openUserPicker(options: UserPickerOptions = {}): void {
  const { multi, pick, initialId, initialIds, allowEmpty, emptyLabel, title, events } = options
  if (multi) setUserSelectMultiIds(initialIds ?? [])

  const params: string[] = []
  if (multi) params.push('multi=1')
  if (pick !== undefined && pick !== '') params.push(`pick=${pick}`)
  if (initialId !== undefined && initialId !== '') params.push(`initialId=${initialId}`)
  if (allowEmpty) params.push('allowEmpty=1')
  if (emptyLabel) params.push(`emptyLabel=${encodeURIComponent(emptyLabel)}`)
  if (title) params.push(`title=${encodeURIComponent(title)}`)

  const query = params.length ? `?${params.join('&')}` : ''
  uni.navigateTo({
    url: appendNavFromParam(`${ROUTES.IAM.USER_SELECT}${query}`),
    ...(events ? { events } : {}),
  })
}

/** 组织/岗位选择器入参 */
export interface OrgTreePickerOptions {
  type: 'dept' | 'post' | 'dept-multi' | 'dept-parent' | 'post-parent'
  /** 已选 ID（多选回填） */
  selectedIds?: number[]
  /** 已选 ID（单选回填，空字符串表示清空） */
  selectedId?: number | string | null
  /** 需要排除的节点 */
  excludeId?: number
  allowEmpty?: boolean
  emptyLabel?: string
  title?: string
}

/** 打开部门/岗位选择页（自动写入回填缓存并拼接统一 query） */
export function openOrgTreePicker(options: OrgTreePickerOptions): void {
  const { type, selectedIds, selectedId, excludeId, allowEmpty, emptyLabel, title } = options
  // 上级部门/岗位选择只通过 query.selectedId 回填，不写多选缓存
  if (type === 'dept' || type === 'dept-multi') setTreeSelectDeptIds(selectedIds ?? [])
  else if (type === 'post') setTreeSelectPostIds(selectedIds ?? [])

  const params = [`type=${type}`]
  if (allowEmpty) params.push('allowEmpty=1')
  if (selectedId !== undefined && selectedId !== null) params.push(`selectedId=${selectedId}`)
  if (excludeId !== undefined) params.push(`excludeId=${excludeId}`)
  if (emptyLabel) params.push(`emptyLabel=${encodeURIComponent(emptyLabel)}`)
  if (title) params.push(`title=${encodeURIComponent(title)}`)

  uni.navigateTo({ url: appendNavFromParam(`${ROUTES.IAM.ORG_TREE_SELECT}?${params.join('&')}`) })
}
